import { describe, expect, it } from "vitest";
import { absoluteUrl, siteUrl } from "./site";

describe("absoluteUrl", () => {
  it("상대 주소를 사이트 주소 기준 절대 주소로 바꾼다", () => {
    expect(absoluteUrl("/api/tracks/4/audio")).toBe(`${siteUrl.origin}/api/tracks/4/audio`);
  });
  it("이미 절대 주소면 그대로 둔다", () => {
    expect(absoluteUrl("https://cdn.example.com/a.mp3")).toBe("https://cdn.example.com/a.mp3");
  });
});
