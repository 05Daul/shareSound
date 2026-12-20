import { render, screen } from "@testing-library/react";
import createClient from "openapi-fetch";
import { describe, expect, it, vi } from "vitest";
import type { paths } from "@/api/schema";
import { MyUploads } from "./MyUploads";

// 테스트 환경의 Request는 상대 주소를 받지 않아, 로그인한 화면이 쓰는 api만 절대 주소로 바꿔 넣는다.
const backend = vi.fn<(request: Request) => Promise<Response>>();
vi.mock("@/components/auth/AuthProvider", () => ({
  useAuth: () => ({ api: createClient<paths>({ baseUrl: "http://localhost", fetch: backend }) }),
}));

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
});
