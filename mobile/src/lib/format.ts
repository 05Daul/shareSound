// 웹 web/src/lib/format.ts와 같은 규칙이다. 바꾸면 함께 바꾼다.

/** 초를 "3:42"나 "1:02:05"로. */
export function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.round(totalSeconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = String(s % 60).padStart(2, "0");
  return h > 0 ? `${h}:${String(m).padStart(2, "0")}:${sec}` : `${m}:${sec}`;
}

/** 1,000 미만은 그대로, 그 이상은 "1.2만"처럼 줄여서. Hermes의 Intl이 compact를 모르면 숫자를 그대로 쓴다. */
export function formatCount(n: number): string {
  try {
    return new Intl.NumberFormat("ko-KR", { notation: "compact", maximumFractionDigits: 1 }).format(n);
  } catch {
    return String(n);
  }
}
