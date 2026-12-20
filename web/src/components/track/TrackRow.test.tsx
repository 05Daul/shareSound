import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { TrackResponse } from "@/api/types";
import { TrackRow } from "./TrackRow";

const base: TrackResponse = {
  id: 7,
  title: "밤편지",
  durationSec: 222,
  waveform: [10, 40, 80],
  plays: 12000,
  createdAt: "2026-12-20T00:00:00Z",
  user: { id: 3, name: "minseo", avatarUrl: null },
  status: "READY",
  audioUrl: "/api/tracks/7/audio",
  coverUrl: null,
  failureReason: null,
};

describe("TrackRow", () => {
  it("제목, 올린 사람, 재생 수, 길이를 보여 주고 상세로 연결한다", () => {
    render(<TrackRow track={base} />);
    const link = screen.getByRole("link");
    expect(link).toHaveAttribute("href", "/tracks/7");
    expect(link).toHaveTextContent("밤편지");
    expect(link).toHaveTextContent("minseo · 재생 1.2만");
    expect(link).toHaveTextContent("3:42");
  });

  it("커버가 없어도(null) 깨지지 않는다", () => {
    render(<TrackRow track={base} />);
    expect(screen.queryByRole("img", { name: "" })).toBeNull();
    expect(screen.getByRole("img", { name: "밤편지 파형" })).toBeInTheDocument();
  });

  it("처리 중이라 파형이 비어 있으면 평평한 막대를 그린다", () => {
    render(<TrackRow track={{ ...base, status: "PROCESSING", waveform: [], audioUrl: null }} />);
    expect(screen.getByRole("img", { name: "밤편지 파형" })).toHaveAttribute("data-flat", "true");
  });
});
