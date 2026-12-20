import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ClipResponse } from "@/api/types";
import { ClipPoster } from "./ClipPoster";

const base: ClipResponse = {
  id: 5,
  caption: "비 오는 날",
  durationSec: 42,
  views: 10,
  createdAt: "2026-12-20T00:00:00Z",
  user: { id: 3, name: "soyeon", avatarUrl: null },
  trackId: null,
  status: "READY",
  videoUrl: "/api/clips/5/video",
  thumbnailUrl: "/api/clips/5/thumbnail",
  failureReason: null,
};

describe("ClipPoster", () => {
  it("설명과 길이를 보여 주고 상세로 연결한다", () => {
    render(<ClipPoster clip={base} />);
    const link = screen.getByRole("link");
    expect(link).toHaveAttribute("href", "/clips/5");
    expect(link).toHaveAttribute("data-kind", "video");
    expect(link).toHaveTextContent("비 오는 날");
    expect(link).toHaveTextContent("0:42");
  });

  it("설명이 없으면(null) 올린 사람 이름으로 대신한다", () => {
    render(<ClipPoster clip={{ ...base, caption: null }} />);
    expect(screen.getByRole("link")).toHaveTextContent("soyeon의 클립");
  });

  it("썸네일이 없어도(null) 이미지 없이 그린다", () => {
    const { container } = render(<ClipPoster clip={{ ...base, thumbnailUrl: null }} />);
    expect(container.querySelector("img")).toBeNull();
  });
});
