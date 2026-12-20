import { describe, expect, it } from "vitest";
import { barsThatFit, resample } from "./waveform";

describe("resample", () => {
  it("묶음마다 가장 큰 값을 고른다(봉우리를 지킨다)", () => {
    expect(resample([1, 9, 2, 3, 8, 4], 3)).toEqual([9, 3, 8]);
  });
  it("막대 수 이상을 요청하면 그대로 돌려준다", () => {
    const bars = [5, 6, 7];
    expect(resample(bars, 3)).toBe(bars);
    expect(resample(bars, 10)).toBe(bars);
  });
  it("100개를 40개로 줄여도 가장 큰 값 100이 남는다", () => {
    const bars = Array.from({ length: 100 }, (_, i) => (i === 57 ? 100 : i % 30));
    const out = resample(bars, 40);
    expect(out).toHaveLength(40);
    expect(Math.max(...out)).toBe(100);
  });
  it("0 이하는 빈 배열, 빈 입력은 빈 배열", () => {
    expect(resample([1, 2], 0)).toEqual([]);
    expect(resample([], 5)).toEqual([]);
  });
});

describe("barsThatFit", () => {
  it("막대와 간격이 들어가는 만큼", () => {
    expect(barsThatFit(163, 3, 2)).toBe(33);
    expect(barsThatFit(1000, 3, 2)).toBe(200);
  });
  it("아주 좁아도 최소 개수는 보장한다", () => {
    expect(barsThatFit(10, 3, 2)).toBe(12);
  });
});
