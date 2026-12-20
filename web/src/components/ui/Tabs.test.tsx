import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Tabs, type TabItem } from "./Tabs";

const items: TabItem[] = [
  { key: "tracks", label: "트랙", href: "/?tab=tracks", kind: "audio" },
  { key: "clips", label: "클립", href: "/?tab=clips", kind: "video" },
];

describe("Tabs", () => {
  it("탭마다 링크를 만들고 선택된 탭에만 aria-current를 단다", () => {
    render(<Tabs items={items} activeKey="clips" label="탭" />);
    expect(screen.getByRole("link", { name: "클립" })).toHaveAttribute("aria-current", "page");
    expect(screen.getByRole("link", { name: "트랙" })).not.toHaveAttribute("aria-current");
    expect(screen.getByRole("link", { name: "트랙" })).toHaveAttribute("href", "/?tab=tracks");
  });

  it("탭마다 종류 색을 data-kind로 받는다", () => {
    render(<Tabs items={items} activeKey="tracks" label="탭" />);
    expect(screen.getByRole("link", { name: "트랙" })).toHaveAttribute("data-kind", "audio");
    expect(screen.getByRole("link", { name: "클립" })).toHaveAttribute("data-kind", "video");
  });
});
