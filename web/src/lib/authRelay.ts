import { NextResponse, type NextRequest } from "next/server";
import type { AuthResponse, SessionResponse } from "@/api/types";

/**
 * 웹 서버가 백엔드의 /api/auth/*를 중계한다(BFF). 리프레시 토큰은 httpOnly 쿠키에만 두어 브라우저 JS가 읽지 못하고,
 * 브라우저에는 액세스 토큰과 사용자만 준다. 라우트 핸들러(src/app/auth/*)만 이 파일을 쓴다.
 */
export const REFRESH_COOKIE = "ss_refresh";

/** 백엔드 리프레시 토큰의 수명(30일)과 같다. */
const REFRESH_MAX_AGE = 30 * 24 * 60 * 60;

/** 개발용 로그인을 보여 주고 중계할지. 서버 환경변수로만 정하며 기본은 꺼짐이다. */
export function devLoginEnabled(): boolean {
  return process.env.DEV_LOGIN === "true";
}

function backendUrl(): string {
  return process.env.BACKEND_URL ?? "http://localhost:8080";
}

function message(status: number, text: string): NextResponse {
  return NextResponse.json({ message: text }, { status, headers: { "Cache-Control": "no-store" } });
}

export function notFound(): NextResponse {
  return message(404, "찾을 수 없습니다.");
}

export function refreshTokenOf(request: NextRequest): string | undefined {
  return request.cookies.get(REFRESH_COOKIE)?.value || undefined;
}

/** 운영(https)에서는 Secure. path가 /라서 서버 컴포넌트가 쿠키 유무로 로그인 여부를 미리 안다. */
function setCookie(response: NextResponse, value: string, maxAge: number): NextResponse {
  response.cookies.set(REFRESH_COOKIE, value, { httpOnly: true, sameSite: "lax", secure: process.env.NODE_ENV === "production", path: "/", maxAge });
  return response;
}

function clearCookie(response: NextResponse): NextResponse {
  return setCookie(response, "", 0);
}

async function post(path: string, body: unknown): Promise<Response> {
  return fetch(`${backendUrl()}${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    cache: "no-store",
  });
}

function isAuthResponse(value: unknown): value is AuthResponse {
  if (typeof value !== "object" || value === null) return false;
  const v = value as Record<string, unknown>;
  return typeof v.accessToken === "string" && typeof v.refreshToken === "string" && typeof v.user === "object" && v.user !== null;
}

/**
 * 로그인이나 갱신을 백엔드에 보내고, 성공하면 리프레시 토큰을 본문에서 빼 쿠키로 내린다.
 * 갱신이 거절되면(4xx) 쿠키도 지운다. 백엔드가 응답하지 않거나 5xx면 쿠키를 그대로 둔다(잠깐의 장애로 로그아웃시키지 않는다).
 */
export async function issueSession(path: "/api/auth/dev" | "/api/auth/refresh", body: unknown): Promise<NextResponse> {
  let upstream: Response;
  try {
    upstream = await post(path, body);
  } catch {
    return message(502, "서버에 연결하지 못했습니다.");
  }
  if (!upstream.ok) {
    const error = (await upstream.json().catch(() => null)) as { message?: unknown } | null;
    const text = typeof error?.message === "string" ? error.message : `요청에 실패했습니다 (${upstream.status})`;
    const response = message(upstream.status, text);
    return path === "/api/auth/refresh" && upstream.status < 500 ? clearCookie(response) : response;
  }
  const parsed: unknown = await upstream.json().catch(() => null);
  if (!isAuthResponse(parsed)) return message(502, "서버 응답이 올바르지 않습니다.");

  const { refreshToken, ...session } = parsed;
  const response = NextResponse.json(session satisfies SessionResponse, { headers: { "Cache-Control": "no-store" } });
  return setCookie(response, refreshToken, REFRESH_MAX_AGE);
}

export async function refreshSession(request: NextRequest): Promise<NextResponse> {
  const refreshToken = refreshTokenOf(request);
  if (!refreshToken) return message(401, "로그인이 필요합니다.");
  return issueSession("/api/auth/refresh", { refreshToken });
}

/** 쿠키를 지우고 백엔드에서 토큰을 폐기한다. 백엔드가 실패해도 이 브라우저는 로그아웃 상태가 된다. */
export async function endSession(request: NextRequest): Promise<NextResponse> {
  const refreshToken = refreshTokenOf(request);
  if (refreshToken) await post("/api/auth/logout", { refreshToken }).catch(() => undefined);
  return clearCookie(new NextResponse(null, { status: 204, headers: { "Cache-Control": "no-store" } }));
}
