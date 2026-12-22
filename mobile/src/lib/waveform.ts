// 웹 web/src/lib/waveform.ts와 같은 규칙이다. 바꾸면 함께 바꾼다.

/**
 * 막대를 count개로 줄인다. 묶음마다 가장 큰 값을 골라 봉우리가 사라지지 않게 한다.
 * count가 막대 수 이상이면 그대로 돌려준다(늘리지 않는다).
 */
export function resample(bars: readonly number[], count: number): number[] {
  if (count <= 0) return [];
  if (count >= bars.length) return [...bars];
  return Array.from({ length: count }, (_, i) => {
    const from = Math.floor((i * bars.length) / count);
    const to = Math.max(from + 1, Math.floor(((i + 1) * bars.length) / count));
    return Math.max(...bars.slice(from, to));
  });
}

/** 너비 안에 막대(barPx)와 간격(gapPx)이 몇 개 들어가는지. 너무 적어지지 않게 최소를 둔다. */
export function barsThatFit(widthPx: number, barPx: number, gapPx: number, min = 12): number {
  return Math.max(min, Math.floor((widthPx + gapPx) / (barPx + gapPx)));
}
