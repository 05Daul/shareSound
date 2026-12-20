"use client";

import createClient, { type Client } from "openapi-fetch";
import { createContext, useContext, useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import type { paths } from "@/api/schema";
import { createSession, type AuthState, type Session } from "@/api/session";

type Auth = { state: AuthState; session: Session; api: Client<paths> };

const AuthContext = createContext<Auth | null>(null);

/**
 * 로그인 상태를 화면 전체에 준다. hasSession은 서버가 리프레시 쿠키 유무로 정한 값이라, 첫 화면부터
 * "로그인" 버튼과 아바타 자리를 구분해 그린다(깜빡임 없음). 액세스 토큰은 메모리에만 있으므로 쿠키가 있으면
 * 페이지를 열 때 /auth/refresh를 한 번 불러 되살린다.
 */
export function AuthProvider({ hasSession, children }: { hasSession: boolean; children: ReactNode }) {
  const [session] = useState(() => createSession({ initial: hasSession ? { status: "restoring" } : { status: "signedOut" } }));
  const [api] = useState(() => createClient<paths>({ baseUrl: "", fetch: session.fetch }));
  const state = useSyncExternalStore(session.subscribe, session.getState, session.getState);

  useEffect(() => {
    if (hasSession) void session.refresh();
  }, [hasSession, session]);

  return <AuthContext.Provider value={{ state, session, api }}>{children}</AuthContext.Provider>;
}

export function useAuth(): Auth {
  const auth = useContext(AuthContext);
  if (!auth) throw new Error("AuthProvider 안에서만 쓸 수 있습니다.");
  return auth;
}
