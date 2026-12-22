import { posterColumns, posterWidth } from "./layout";
import { resolveTheme } from "./theme";

const noInsets = { top: 0, right: 0, bottom: 0, left: 0 };

describe("resolveTheme", () => {
  it("clamp 값은 창 너비로 정한다(웹과 같은 식)", () => {
    // --text-xl: clamp(1.375rem, 1.1rem + 1.2vw, 2rem) = clamp(22, 17.6 + 1.2% * 너비, 32)
    expect(resolveTheme({ width: 320, insets: noInsets, reduceMotion: false }).textXl).toBe(22);
    expect(resolveTheme({ width: 430, insets: noInsets, reduceMotion: false }).textXl).toBe(23);
    expect(resolveTheme({ width: 1366, insets: noInsets, reduceMotion: false }).textXl).toBe(32);
    // --cover-lg: clamp(7rem, 30vw, 11rem)
    expect(resolveTheme({ width: 390, insets: noInsets, reduceMotion: false }).coverLg).toBe(117);
  });

  it("좌우 여백은 16과 안전 영역 중 큰 값이다(가로 화면의 노치)", () => {
    expect(resolveTheme({ width: 390, insets: { top: 47, right: 0, bottom: 34, left: 0 }, reduceMotion: false }).gutter).toBe(16);
    const landscape = resolveTheme({ width: 844, insets: { top: 0, right: 47, bottom: 21, left: 47 }, reduceMotion: false });
    expect(landscape.gutter).toBe(47);
    expect(landscape.safeBottom).toBe(21);
  });

  it("본문 폭은 여백을 빼고 웹의 최대 폭(736)을 넘지 않는다", () => {
    expect(resolveTheme({ width: 390, insets: noInsets, reduceMotion: false }).contentWidth).toBe(358);
    expect(resolveTheme({ width: 1024, insets: noInsets, reduceMotion: false }).contentWidth).toBe(736);
  });

  it("움직임 줄이기를 켜면 움직임 시간이 0이다", () => {
    expect(resolveTheme({ width: 390, insets: noInsets, reduceMotion: false }).durationFast).toBe(120);
    expect(resolveTheme({ width: 390, insets: noInsets, reduceMotion: true }).durationFast).toBe(0);
  });
});

describe("posterColumns", () => {
  // 웹과 같은 숫자: 포스터 최소 152, 간격 12, 좌우 여백 16(docs/architecture.md 썸네일 근거)
  const columnsAt = (screen: number) => {
    const t = resolveTheme({ width: screen, insets: noInsets, reduceMotion: false });
    return posterColumns(t.contentWidth, t.posterMin, t.space3);
  };

  it("폰(360~430)은 2열, 511까지 2열, 512부터 3열, 넓은 화면은 4열", () => {
    expect(columnsAt(360)).toBe(2);
    expect(columnsAt(430)).toBe(2);
    expect(columnsAt(511)).toBe(2);
    expect(columnsAt(512)).toBe(3);
    expect(columnsAt(1024)).toBe(4);
  });

  it("칸 폭은 간격을 뺀 나머지를 나눈다", () => {
    expect(posterWidth(358, 2, 12)).toBe(173);
    expect(posterColumns(100, 152, 12)).toBe(1);
  });
});
