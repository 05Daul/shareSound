/** 사이트의 공개 주소. 공유 미리보기가 이 주소를 기준으로 절대 주소를 만든다. */
export const siteUrl = new URL(process.env.SITE_URL ?? "http://localhost:3000");

/** "/api/tracks/1/audio" 같은 상대 주소를 절대 주소로. Next가 알아서 바꿔 주지 않는 곳(og:audio, og:video)에 쓴다. */
export function absoluteUrl(path: string): string {
  return new URL(path, siteUrl).toString();
}
