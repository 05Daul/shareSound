import { apiOrigin } from "./env";

/**
 * API가 돌려주는 상대 주소(/api/tracks/1/cover?v=...)를 앱이 열 수 있는 절대 주소로 바꾼다.
 * 웹은 같은 출처라 상대 주소를 그대로 쓰지만, 앱에는 출처가 없어 백엔드 출처를 붙여야 한다.
 * - null, 빈 문자열은 null(사진이나 커버가 없는 경우)
 * - http(s) 절대 주소는 그대로(나중에 저장소나 CDN 주소를 돌려줄 때)
 * - "//"로 시작하는 주소와 다른 스킴(javascript:, file: 등)은 null. 다른 호스트로 새지 않게 한다
 */
export function absoluteUrl(path: string | null | undefined, origin: string = apiOrigin()): string | null {
  if (!path) return null;
  if (/^https?:\/\//i.test(path)) return path;
  if (path.startsWith("/") && !path.startsWith("//")) return origin + path;
  return null;
}
