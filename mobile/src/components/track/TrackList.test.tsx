import { fireEvent, render, screen } from "@testing-library/react-native";
import { SafeAreaProvider } from "react-native-safe-area-context";
import type { TrackPage, TrackResponse } from "@/api/types";
import { TrackList } from "./TrackList";

const metrics = { frame: { x: 0, y: 0, width: 390, height: 844 }, insets: { top: 47, right: 0, bottom: 34, left: 0 } };

function track(overrides: Partial<TrackResponse>): TrackResponse {
  return {
    id: 1,
    title: "밤의 노래",
    durationSec: 222,
    waveform: [10, 50, 100, 30],
    plays: 12,
    createdAt: "2026-12-20T10:00:00Z",
    user: { id: 7, name: "다울", avatarUrl: null },
    status: "READY",
    audioUrl: "/api/tracks/1/audio?v=a",
    coverUrl: "/api/tracks/1/cover?v=b",
    failureReason: null,
    ...overrides,
  };
}

function page(items: TrackResponse[]): TrackPage {
  return { items, page: 0, size: 20, totalItems: items.length };
}

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

let fetchMock: jest.Mock<Promise<Response>, [Request]>;
beforeEach(() => {
  fetchMock = jest.fn();
  globalThis.fetch = fetchMock as unknown as typeof fetch;
});

async function renderList() {
  return render(
    <SafeAreaProvider initialMetrics={metrics}>
      <TrackList />
    </SafeAreaProvider>,
  );
}

describe("TrackList", () => {
  it("백엔드의 공개 트랙 목록 첫 쪽을 가져와 제목, 올린 사람, 길이, 커버를 보여 준다", async () => {
    fetchMock.mockResolvedValue(json(page([track({}), track({ id: 2, title: "새벽", coverUrl: null, durationSec: 3725 })])));
    await renderList();

    expect(await screen.findByText("밤의 노래")).toBeOnTheScreen();
    expect(screen.getByText("새벽")).toBeOnTheScreen();
    expect(screen.getByText("3:42")).toBeOnTheScreen();
    expect(screen.getByText("1:02:05")).toBeOnTheScreen();
    expect(screen.getAllByText(/^다울 · 재생 /)).toHaveLength(2);
    // API의 상대 주소를 백엔드 출처의 절대 주소로 바꿔 연다. 커버가 없으면 빈 면이다.
    expect(screen.getByTestId("cover-image").props.source).toEqual({ uri: "http://localhost:8080/api/tracks/1/cover?v=b" });
    expect(screen.getAllByTestId("cover-placeholder")).toHaveLength(1);

    const request = fetchMock.mock.calls[0]?.[0];
    expect(request?.method).toBe("GET");
    expect(request?.url).toBe("http://localhost:8080/api/tracks?size=20");
  });

  it("트랙이 없으면 비어 있다고 알린다", async () => {
    fetchMock.mockResolvedValue(json(page([])));
    await renderList();
    expect(await screen.findByText("아직 올라온 트랙이 없습니다.")).toBeOnTheScreen();
  });

  it("서버 오류면 실패를 알리고, 다시 시도하면 목록을 보여 준다", async () => {
    fetchMock.mockResolvedValueOnce(json({ message: "서버 오류가 발생했습니다." }, 500));
    await renderList();
    expect(await screen.findByText(/트랙 목록을 가져오지 못했습니다/)).toBeOnTheScreen();
    expect(screen.queryByText("밤의 노래")).toBeNull();

    fetchMock.mockResolvedValueOnce(json(page([track({})])));
    await fireEvent.press(screen.getByRole("button", { name: "다시 시도" }));
    expect(await screen.findByText("밤의 노래")).toBeOnTheScreen();
    expect(screen.queryByText(/가져오지 못했습니다/)).toBeNull();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("서버에 닿지 못해도 실패를 알린다", async () => {
    fetchMock.mockRejectedValue(new TypeError("Network request failed"));
    await renderList();
    expect(await screen.findByText(/트랙 목록을 가져오지 못했습니다/)).toBeOnTheScreen();
    expect(screen.getByRole("button", { name: "다시 시도" })).toBeOnTheScreen();
  });
});
