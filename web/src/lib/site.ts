import { siteUrl as readSiteUrl } from "./env";

/** 사이트의 공개 주소. 공유 미리보기가 이 주소를 기준으로 절대 주소를 만든다. */
export const siteUrl = readSiteUrl();

/** "/api/tracks/1/audio" 같은 상대 주소를 절대 주소로. Next가 알아서 바꿔 주지 않는 곳(og:audio, og:video)에 쓴다. */
export function absoluteUrl(path: string): string {
  return new URL(path, siteUrl).toString();
}

const LOCAL = "http://local.invalid";

/**
 * 로그인 뒤 돌아갈 주소(next 파라미터). 같은 출처의 상대 경로만 받고, 아니면 "/"로 보낸다(오픈 리다이렉트 방지).
 * "//evil.com", "/\evil.com", 탭이나 줄바꿈을 섞은 주소는 브라우저가 다른 출처로 읽으므로 URL 파서로 출처를 확인한다.
 */
export function safeNext(value: string | null | undefined): string {
  if (!value || !value.startsWith("/")) return "/";
  try {
    const url = new URL(value, LOCAL);
    return url.origin === LOCAL ? `${url.pathname}${url.search}${url.hash}` : "/";
  } catch {
    return "/";
  }
}

/** 로그인 화면 주소. 로그인하면 here로 돌아온다. */
export function loginUrl(here: string): string {
  const next = safeNext(here);
  return next === "/" ? "/login" : `/login?next=${encodeURIComponent(next)}`;
}
