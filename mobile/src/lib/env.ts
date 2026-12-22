// 앱의 환경변수는 이 파일에서만 읽는다(env.test.ts가 다른 파일의 process.env를 막는다).
// Expo는 EXPO_PUBLIC_로 시작하는 변수를 번들을 만들 때 글자로 박는다. 점 표기(process.env.EXPO_PUBLIC_X)로 읽어야 바뀐다.
// 값은 앱 안에서 누구나 볼 수 있으므로 비밀값을 두지 않는다.

export const DEFAULT_API_ORIGIN = "http://localhost:8080";

/** "http(s)://호스트[:포트]"만 받고 끝의 /를 지운다. 비어 있으면 기본값. 모양이 틀리면 실행하자마자 알 수 있게 던진다. */
export function normalizeOrigin(value: string | undefined): string {
  const v = value?.trim();
  if (!v) return DEFAULT_API_ORIGIN;
  const m = /^(https?:\/\/[^/?#\s]+)\/*$/i.exec(v);
  if (!m?.[1]) throw new Error(`EXPO_PUBLIC_API_ORIGIN은 http(s)://호스트[:포트] 모양이어야 합니다: ${v}`);
  return m[1];
}

/** 앱이 부르는 백엔드 출처. 시뮬레이터는 Mac의 localhost에 닿지만 실기기와 안드로이드 에뮬레이터는 닿지 않는다. */
export function apiOrigin(): string {
  return normalizeOrigin(process.env.EXPO_PUBLIC_API_ORIGIN);
}
