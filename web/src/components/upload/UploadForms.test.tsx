import { act, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { API_ORIGIN } from "@/api/upload";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { FakeXhr } from "@/test/fakeXhr";
import { ClipUploadForm } from "./ClipUploadForm";
import { TrackUploadForm } from "./TrackUploadForm";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push, replace: vi.fn() }) }));

const user = { id: 3, name: "다울", avatarUrl: null };

beforeEach(() => {
  push.mockReset();
  FakeXhr.install();
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => (url === "/auth/refresh" ? Response.json({ accessToken: "tok", user }) : new Response(null, { status: 404 }))),
  );
});
afterEach(() => vi.unstubAllGlobals());

function signedIn(ui: React.ReactNode) {
  return render(<AuthProvider hasSession>{ui}</AuthProvider>);
}

function file(name: string, size = 10): File {
  const f = new File(["x"], name);
  Object.defineProperty(f, "size", { value: size });
  return f;
}

function choose(label: string, f: File) {
  fireEvent.change(screen.getByLabelText(label), { target: { files: [f] } });
}

async function metaOf(xhr: FakeXhr): Promise<unknown> {
  const meta = xhr.body?.get("meta");
  return meta instanceof Blob ? JSON.parse(await meta.text()) : null;
}

describe("TrackUploadForm", () => {
  it("형식이 다른 음원은 고르자마자 알리고 보낼 수 없다", () => {
    signedIn(<TrackUploadForm />);
    choose("음원", file("song.flac"));
    expect(screen.getByRole("alert")).toHaveTextContent("음원 파일은 mp3, wav, m4a 형식만 올릴 수 있습니다.");
    expect(screen.getByRole("button", { name: "트랙 올리기" })).toBeDisabled();
  });

  it("100MB를 넘는 음원과 5MB를 넘는 커버는 보내기 전에 막는다", () => {
    signedIn(<TrackUploadForm />);
    choose("음원", file("big.mp3", 100 * 1024 * 1024 + 1));
    choose("커버 이미지 (선택)", file("c.png", 5 * 1024 * 1024 + 1));
    const alerts = screen.getAllByRole("alert").map((a) => a.textContent);
    expect(alerts).toEqual(["음원 파일은 100MB를 넘을 수 없습니다.", "커버 이미지 파일은 5MB를 넘을 수 없습니다."]);
    fireEvent.submit(screen.getByRole("button", { name: "트랙 올리기" }));
    expect(FakeXhr.sent).toHaveLength(0);
  });

  it("제목이 비어 있으면 알리고 보내지 않는다", () => {
    signedIn(<TrackUploadForm />);
    choose("음원", file("a.mp3"));
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "   " } });
    fireEvent.click(screen.getByRole("button", { name: "트랙 올리기" }));
    expect(screen.getByRole("alert")).toHaveTextContent("제목을 입력해 주세요.");
    expect(FakeXhr.sent).toHaveLength(0);
  });

  it("제목과 파일을 백엔드로 바로 보내고 진행률을 보이며, 끝나면 내 업로드로 간다", async () => {
    signedIn(<TrackUploadForm />);
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "밤편지" } });
    choose("음원", file("a.wav"));
    choose("커버 이미지 (선택)", file("c.JPEG"));
    fireEvent.click(screen.getByRole("button", { name: "트랙 올리기" }));

    const xhr = await FakeXhr.next();
    expect(xhr.url).toBe(`${API_ORIGIN}/api/tracks`);
    expect(xhr.headers.Authorization).toBe("Bearer tok");
    expect(await metaOf(xhr)).toEqual({ title: "밤편지" });
    expect((xhr.body?.get("audio") as File).name).toBe("a.wav");
    expect((xhr.body?.get("cover") as File).name).toBe("c.JPEG");

    act(() => xhr.progress(40, 100));
    expect(screen.getByRole("progressbar", { name: "올리는 중" })).toHaveAttribute("aria-valuenow", "40");

    await act(async () => xhr.respond(201, { id: 1 }));
    expect(push).toHaveBeenCalledWith("/me/uploads?tab=tracks");
  });

  it("서버가 거절하면 서버의 문구를 보이고 다시 보낼 수 있다", async () => {
    signedIn(<TrackUploadForm />);
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "곡" } });
    choose("음원", file("a.mp3"));
    fireEvent.click(screen.getByRole("button", { name: "트랙 올리기" }));

    await act(async () => (await FakeXhr.next()).respond(400, { message: "음원 파일을 읽을 수 없습니다." }));
    expect(screen.getByRole("alert")).toHaveTextContent("음원 파일을 읽을 수 없습니다.");
    expect(screen.getByRole("button", { name: "트랙 올리기" })).toBeEnabled();
    expect(push).not.toHaveBeenCalled();
  });

  it("취소를 누르면 전송을 멈추고 취소했다고 알린다", async () => {
    signedIn(<TrackUploadForm />);
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "곡" } });
    choose("음원", file("a.mp3"));
    fireEvent.click(screen.getByRole("button", { name: "트랙 올리기" }));
    const xhr = await FakeXhr.next();

    await act(async () => fireEvent.click(screen.getByRole("button", { name: "취소" })));
    expect(xhr.aborted).toBe(true);
    expect(screen.getByRole("status")).toHaveTextContent("올리기를 취소했습니다.");
  });
});

describe("ClipUploadForm", () => {
  const songs = [
    { id: 7, title: "밤편지", user },
    { id: 8, title: "봄날", user },
  ];

  it("이 곡 부르기로 들어오면 그 곡을 미리 골라 두고 trackId와 캡션을 함께 보낸다", async () => {
    signedIn(<ClipUploadForm songs={songs} initialTrackId={8} />);
    expect(screen.getByLabelText("부른 곡 (선택)")).toHaveValue("8");

    choose("영상", file("v.mov"));
    fireEvent.change(screen.getByLabelText("캡션 (선택)"), { target: { value: "불러 봤어요" } });
    fireEvent.click(screen.getByRole("button", { name: "클립 올리기" }));

    const xhr = await FakeXhr.next();
    expect(xhr.url).toBe(`${API_ORIGIN}/api/clips`);
    expect(await metaOf(xhr)).toEqual({ caption: "불러 봤어요", trackId: 8 });
    await act(async () => xhr.respond(201, {}));
    expect(push).toHaveBeenCalledWith("/me/uploads?tab=clips");
  });

  it("곡을 고르지 않으면 trackId와 캡션을 비워 보낸다", async () => {
    signedIn(<ClipUploadForm songs={songs} initialTrackId={99} />);
    expect(screen.getByLabelText("부른 곡 (선택)")).toHaveValue("");
    choose("영상", file("v.webm"));
    fireEvent.click(screen.getByRole("button", { name: "클립 올리기" }));
    expect(await metaOf(await FakeXhr.next())).toEqual({ caption: null, trackId: null });
  });

  it("200MB를 넘는 영상은 보내기 전에 막는다", () => {
    signedIn(<ClipUploadForm songs={songs} />);
    choose("영상", file("v.mp4", 200 * 1024 * 1024 + 1));
    expect(screen.getByRole("alert")).toHaveTextContent("영상 파일은 200MB를 넘을 수 없습니다.");
    expect(screen.getByRole("button", { name: "클립 올리기" })).toBeDisabled();
  });
});
