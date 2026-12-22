/**
 * 포스터 격자의 열 수. 웹의 grid-template-columns: repeat(auto-fill, minmax(--poster-min, 1fr))와 같은 계산이다.
 * 기종이 아니라 본문 폭으로 정한다(docs/architecture.md "영상(클립) 처리"의 썸네일 크기 근거와 같은 숫자).
 */
export function posterColumns(contentWidth: number, posterMin: number, gap: number): number {
  return Math.max(1, Math.floor((contentWidth + gap) / (posterMin + gap)));
}

/** 열 수에 맞춘 칸 하나의 폭. 칸 사이 간격을 뺀 나머지를 똑같이 나눈다(웹의 1fr). */
export function posterWidth(contentWidth: number, columns: number, gap: number): number {
  return (contentWidth - gap * (columns - 1)) / columns;
}
