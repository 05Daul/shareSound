import { describe, expect, it } from "vitest";
import { absoluteUrl, loginUrl, safeNext, siteUrl } from "./site";

describe("absoluteUrl", () => {
  it("상대 주소를 사이트 주소 기준 절대 주소로 바꾼다", () => {
    expect(absoluteUrl("/api/tracks/4/audio")).toBe(`${siteUrl.origin}/api/tracks/4/audio`);
  });
  it("이미 절대 주소면 그대로 둔다", () => {
    expect(absoluteUrl("https://cdn.example.com/a.mp3")).toBe("https://cdn.example.com/a.mp3");
  });
});

describe("safeNext", () => {
  it("같은 출처의 상대 경로는 쿼리까지 그대로 둔다", () => {
    expect(safeNext("/upload?tab=clips&trackId=3")).toBe("/upload?tab=clips&trackId=3");
  });

  it.each([
    ["다른 출처", "https://evil.com/x"],
    ["프로토콜 상대 주소", "//evil.com"],
    ["역슬래시", "/\\evil.com"],
    ["탭을 섞은 주소", "/\t/evil.com"],
    ["javascript:", "javascript:alert(1)"],
    ["상대 경로가 아닌 값", "upload"],
    ["빈 값", ""],
    ["없음", null],
  ])("%s는 /로 바꾼다", (_, value) => {
    expect(safeNext(value)).toBe("/");
  });
});

describe("loginUrl", () => {
  it("돌아올 주소를 next에 담는다", () => {
    expect(loginUrl("/upload?tab=clips&trackId=3")).toBe("/login?next=%2Fupload%3Ftab%3Dclips%26trackId%3D3");
  });
  it("돌아올 곳이 홈이면 next를 붙이지 않는다", () => {
    expect(loginUrl("/")).toBe("/login");
  });
});
