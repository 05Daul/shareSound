import { describe, expect, it } from "vitest";
import { formatCount, formatDuration, initialOf, parseId } from "./format";

describe("formatDuration", () => {
  it("분과 초로 쓴다", () => {
    expect(formatDuration(0)).toBe("0:00");
    expect(formatDuration(42)).toBe("0:42");
    expect(formatDuration(222)).toBe("3:42");
  });
  it("한 시간이 넘으면 시간을 붙인다", () => {
    expect(formatDuration(3725)).toBe("1:02:05");
  });
  it("음수와 소수는 다듬는다", () => {
    expect(formatDuration(-5)).toBe("0:00");
    expect(formatDuration(59.6)).toBe("1:00");
  });
});

describe("formatCount", () => {
  it("1000 미만은 그대로", () => {
    expect(formatCount(0)).toBe("0");
    expect(formatCount(999)).toBe("999");
  });
  it("큰 수는 줄여서 쓴다", () => {
    expect(formatCount(12000)).toBe("1.2만");
  });
});

describe("initialOf", () => {
  it("첫 글자를 돌려주고 한글과 이모지를 깨뜨리지 않는다", () => {
    expect(initialOf("daul")).toBe("D");
    expect(initialOf("  다울")).toBe("다");
    expect(initialOf("🎵음악")).toBe("🎵");
  });
  it("빈 이름이면 물음표", () => {
    expect(initialOf("   ")).toBe("?");
  });
});

describe("parseId", () => {
  it("양의 정수만 받는다", () => {
    expect(parseId("12")).toBe(12);
    for (const bad of ["0", "-1", "1.5", "abc", "", "01", "1e3", "12abc"]) expect(parseId(bad)).toBeNull();
  });
});
