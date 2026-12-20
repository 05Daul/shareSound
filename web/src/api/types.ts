import type { components } from "./schema";

// 응답과 요청의 타입은 schema.d.ts(생성 파일)에서만 가져온다. 여기서 다시 정의하지 않는다.
export type TrackResponse = components["schemas"]["TrackResponse"];
export type ClipResponse = components["schemas"]["ClipResponse"];
export type ProfileResponse = components["schemas"]["ProfileResponse"];
export type UserResponse = components["schemas"]["UserResponse"];
export type MediaStatus = TrackResponse["status"];
export type Page<T> = { items: T[]; page: number; size: number; totalItems: number };
export type AuthResponse = components["schemas"]["AuthResponse"];
/** 웹 서버(BFF)가 브라우저에 주는 로그인 결과. 리프레시 토큰은 본문이 아니라 httpOnly 쿠키로만 간다. */
export type SessionResponse = Omit<AuthResponse, "refreshToken">;
