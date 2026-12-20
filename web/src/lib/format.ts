/** 초를 "3:42"나 "1:02:05"로. */
export function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.round(totalSeconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = String(s % 60).padStart(2, "0");
  return h > 0 ? `${h}:${String(m).padStart(2, "0")}:${sec}` : `${m}:${sec}`;
}

const compact = new Intl.NumberFormat("ko-KR", { notation: "compact", maximumFractionDigits: 1 });

/** 1,000 미만은 그대로, 그 이상은 "1.2만"처럼 줄여서. */
export function formatCount(n: number): string {
  return compact.format(n);
}

/** 이름의 첫 글자(이니셜). 사진이 없을 때 쓴다. */
export function initialOf(name: string): string {
  return Array.from(name.trim())[0]?.toUpperCase() ?? "?";
}

/** URL의 id 조각을 양의 정수로. 아니면 null. */
export function parseId(value: string): number | null {
  return /^[1-9]\d*$/.test(value) ? Number(value) : null;
}

const dateFormat = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium" });

/** ISO 시각을 "2026. 12. 20."처럼. */
export function formatDate(iso: string): string {
  return dateFormat.format(new Date(iso));
}
