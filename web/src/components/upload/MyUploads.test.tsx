import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import createClient from "openapi-fetch";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { paths } from "@/api/schema";
import { MyUploads } from "./MyUploads";

// 테스트 환경의 Request는 상대 주소를 받지 않아, 로그인한 화면이 쓰는 api만 절대 주소로 바꿔 넣는다.
// 실제 AuthProvider처럼 api는 한 번만 만든다(렌더마다 바뀌면 목록을 끝없이 다시 가져온다).
const backend = vi.fn<(request: Request) => Promise<Response>>();
const api = createClient<paths>({ baseUrl: "http://localhost", fetch: (request: Request) => backend(request) });
vi.mock("@/components/auth/AuthProvider", () => ({ useAuth: () => ({ api }) }));

const user = { id: 3, name: "다울", avatarUrl: null };
const base = { durationSec: 0, waveform: [], plays: 0, createdAt: "2026-12-20T00:00:00Z", user, audioUrl: null, coverUrl: null };

describe("MyUploads", () => {
  it("내 트랙을 가져와 상태와 실패 사유를 보여 준다", async () => {
    const items = [
      { ...base, id: 1, title: "완료된 곡", status: "READY", failureReason: null },
      { ...base, id: 2, title: "깨진 곡", status: "FAILED", failureReason: "음원을 변환하지 못했습니다." },
    ];
    backend.mockImplementation(async (request) =>
      new URL(request.url).pathname === "/api/me/tracks" ? Response.json({ items, page: 0, size: 50, totalItems: 2 }) : new Response(null, { status: 404 }),
    );

    render(<MyUploads tab="tracks" />);

    const failed = await screen.findByRole("link", { name: /깨진 곡/ });
    expect(failed).toHaveAttribute("href", "/tracks/2");
    expect(failed).toHaveTextContent("음원을 변환하지 못했습니다.");
    expect(failed).toHaveTextContent("실패");
    expect(screen.getByRole("link", { name: /완료된 곡/ })).toHaveTextContent("완료");
  });

  describe("삭제", () => {
    const items = [
      { ...base, id: 1, title: "남길 곡", status: "READY", failureReason: null },
      { ...base, id: 2, title: "지울 곡", status: "FAILED", failureReason: "음원을 변환하지 못했습니다." },
    ];
    let deletes: string[];
    let deleteStatus: number;

    beforeEach(() => {
      deletes = [];
      deleteStatus = 204;
      backend.mockReset();
      backend.mockImplementation(async (request) => {
        const path = new URL(request.url).pathname;
        if (request.method === "DELETE") {
          deletes.push(path);
          return deleteStatus === 204 ? new Response(null, { status: 204 }) : Response.json({ message: "서버 오류입니다." }, { status: deleteStatus });
        }
        if (path === "/api/me/tracks") return Response.json({ items, page: 0, size: 50, totalItems: 2 });
        if (path === "/api/me/clips") return Response.json({ items: [{ ...base, id: 9, caption: "지울 클립", views: 0, trackId: null, videoUrl: null, thumbnailUrl: null, status: "PROCESSING", failureReason: null }], page: 0, size: 50, totalItems: 1 });
        return new Response(null, { status: 404 });
      });
    });

    it("삭제 버튼은 줄의 링크 밖에 있고, 한 번 확인한 뒤에만 지운다", async () => {
      render(<MyUploads tab="tracks" />);
      const link = await screen.findByRole("link", { name: /지울 곡/ });
      const button = screen.getByRole("button", { name: "지울 곡 삭제" });
      expect(link).not.toContainElement(button);

      fireEvent.click(button);
      const confirm = screen.getByRole("group", { name: "지울 곡 삭제 확인" });
      expect(confirm).toHaveTextContent("되돌릴 수 없습니다");
      fireEvent.click(within(confirm).getByRole("button", { name: "취소" }));
      expect(screen.queryByRole("group", { name: "지울 곡 삭제 확인" })).toBeNull();
      expect(deletes).toEqual([]);

      fireEvent.click(screen.getByRole("button", { name: "지울 곡 삭제" }));
      await act(async () => fireEvent.click(within(screen.getByRole("group", { name: "지울 곡 삭제 확인" })).getByRole("button", { name: "지우기" })));

      expect(deletes).toEqual(["/api/tracks/2"]);
      await waitFor(() => expect(screen.queryByRole("link", { name: /지울 곡/ })).toBeNull());
      expect(screen.getByRole("link", { name: /남길 곡/ })).toBeInTheDocument();
    });

    it("처리 중인 클립도 지울 수 있고, 이미 지워진 항목(404)은 성공으로 본다", async () => {
      deleteStatus = 404;
      render(<MyUploads tab="clips" />);
      fireEvent.click(await screen.findByRole("button", { name: "지울 클립 삭제" }));
      await act(async () => fireEvent.click(screen.getByRole("button", { name: "지우기" })));

      expect(deletes).toEqual(["/api/clips/9"]);
      await waitFor(() => expect(screen.queryByRole("link", { name: /지울 클립/ })).toBeNull());
      expect(screen.getByText(/아직 올린 클립이 없습니다/)).toBeInTheDocument();
    });

    it("지우지 못하면 서버의 문구를 보이고 줄은 남는다", async () => {
      deleteStatus = 500;
      render(<MyUploads tab="tracks" />);
      fireEvent.click(await screen.findByRole("button", { name: "지울 곡 삭제" }));
      await act(async () => fireEvent.click(screen.getByRole("button", { name: "지우기" })));

      expect(await screen.findByRole("alert")).toHaveTextContent("서버 오류입니다.");
      expect(screen.getByRole("link", { name: /지울 곡/ })).toBeInTheDocument();
    });
  });
});
