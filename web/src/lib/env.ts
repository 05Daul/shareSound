/**
 * 웹이 쓰는 환경변수는 모두 여기서만 읽는다(env.test.ts가 다른 파일의 process.env를 막는다).
 * 변수 목록은 ENV_VARS이고, docs/architecture.md의 "환경변수" 표와 같아야 한다(테스트가 확인한다).
 * 값은 .env 파일이 아니라 실행 환경에서 넣는다. .env 관련 파일은 저장소에 커밋하지 않는다.
 *
 * - server: 웹 서버에서만 읽는다. 함수로 두어 요청 때 읽으므로 같은 빌드를 값만 바꿔 띄울 수 있다.
 *   브라우저에서는 값이 없다(Next는 NEXT_PUBLIC_ 이름만 브라우저 코드에 넣는다).
 * - public: 브라우저 코드에 빌드 때 박힌다. 바꾸면 다시 빌드한다. 비밀값을 두지 않는다.
 */
export type EnvVar = {
  name: string;
  scope: "server" | "public";
  default: string;
  description: string;
};

export const ENV_VARS: readonly EnvVar[] = [
  { name: "BACKEND_URL", scope: "server", default: "http://localhost:8080", description: "웹 서버가 부르는 백엔드 주소. /api/* 중계와 서버 렌더링에 쓴다" },
  { name: "SITE_URL", scope: "server", default: "http://localhost:3000", description: "공유 미리보기(og:)의 절대 주소 기준" },
  { name: "DEV_LOGIN", scope: "server", default: "false", description: "true일 때만 개발용 로그인을 보이고 중계한다. 운영에서는 켜지 않는다" },
  { name: "GOOGLE_CLIENT_ID", scope: "server", default: "(비어 있음)", description: "있으면 Google 로그인 버튼을 준비 중으로 표시한다(SDK 미연동)" },
  { name: "KAKAO_JS_KEY", scope: "server", default: "(비어 있음)", description: "있으면 카카오 로그인 버튼을 준비 중으로 표시한다(SDK 미연동)" },
  { name: "NODE_ENV", scope: "server", default: "(Next가 정함)", description: "production이면 리프레시 쿠키에 Secure를 붙인다" },
  { name: "NEXT_PUBLIC_API_ORIGIN", scope: "public", default: "http://localhost:8080", description: "브라우저가 업로드를 직접 보내는 백엔드 출처. 백엔드 CORS_ALLOWED_ORIGINS와 맞춘다" },
];

export function backendUrl(): string {
  return process.env.BACKEND_URL || "http://localhost:8080";
}

export function siteUrl(): URL {
  return new URL(process.env.SITE_URL || "http://localhost:3000");
}

export function devLoginEnabled(): boolean {
  return process.env.DEV_LOGIN === "true";
}

export function socialLoginConfigured(): { google: boolean; kakao: boolean } {
  return { google: Boolean(process.env.GOOGLE_CLIENT_ID), kakao: Boolean(process.env.KAKAO_JS_KEY) };
}

export function isProduction(): boolean {
  return process.env.NODE_ENV === "production";
}

/** Next가 빌드 때 이 표현식을 값으로 바꾼다. 그래서 변수 이름을 계산하지 말고 글자 그대로 써야 한다. */
export const API_ORIGIN = process.env.NEXT_PUBLIC_API_ORIGIN || "http://localhost:8080";
