import type { SessionResponse, UserResponse } from "./types";

/**
 * 브라우저의 로그인 상태. 액세스 토큰은 이 객체의 메모리에만 있고 localStorage 등에 쓰지 않는다.
 * 리프레시 토큰은 httpOnly 쿠키라 여기서 볼 수 없고, 웹 서버의 /auth/*가 쿠키로 처리한다.
 */
export type AuthState =
  | { status: "restoring" } // 쿠키가 있어 /auth/refresh로 되살리는 중
  | { status: "signedOut" }
  | { status: "signedIn"; user: UserResponse };

/** 탭 사이에 갱신을 한 줄로 세운다. 브라우저에서는 Web Locks API를 쓴다. */
export type Lock = <T>(run: () => Promise<T>) => Promise<T>;

type Fetch = (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>;

export type Session = {
  getState: () => AuthState;
  subscribe: (listener: () => void) => () => void;
  /** 쿠키로 액세스 토큰을 다시 받는다. 동시에 여러 번 불러도 갱신은 한 번만 일어난다. */
  refresh: () => Promise<boolean>;
  /** 성공하면 null, 실패하면 보여 줄 문구. */
  signInDev: (name: string) => Promise<string | null>;
  signOut: () => Promise<void>;
  /**
   * 계정을 지운 뒤에 부른다. 리프레시 쿠키를 지우고(웹 서버 /auth/logout) 메모리의 토큰을 버린다.
   * 상태는 바꾸지 않는다. 바꾸면 로그인이 필요한 화면(RequireAuth)이 먼저 로그인 화면으로 보내므로, 부르는 쪽이 페이지를 새로 연다.
   */
  discard: () => Promise<void>;
  /** 이름이나 사진을 바꾼 뒤 서버가 돌려준 사용자로 바꾼다. 로그인 상태가 아니면 아무것도 하지 않는다. */
  setUser: (user: UserResponse) => void;
  /** openapi-fetch의 fetch 자리에 넣는다. 토큰을 붙이고, 401이면 한 번 갱신한 뒤 다시 보낸다. */
  fetch: (request: Request) => Promise<Response>;
  /** fetch를 거치지 않는 요청(업로드 XHR)에 붙일 현재 액세스 토큰. 진행 중인 갱신이 있으면 기다린다. */
  token: () => Promise<string | null>;
};

const browserLock: Lock = async <T,>(run: () => Promise<T>): Promise<T> => {
  if (typeof navigator === "undefined" || !navigator.locks) return run();
  let result: T | undefined;
  await navigator.locks.request("sharesound-auth-refresh", async () => {
    result = await run();
  });
  return result as T;
};

export function createSession({
  initial,
  fetch = (input, init) => globalThis.fetch(input, init),
  lock = browserLock,
}: {
  initial: AuthState;
  fetch?: Fetch;
  lock?: Lock;
}): Session {
  let state = initial;
  let accessToken: string | null = null;
  let refreshing: Promise<boolean> | null = null;
  const listeners = new Set<() => void>();

  function set(next: AuthState, token: string | null) {
    state = next;
    accessToken = token;
    listeners.forEach((l) => l());
  }

  async function accept(response: Response): Promise<boolean> {
    if (!response.ok) return false;
    const body = (await response.json()) as SessionResponse;
    set({ status: "signedIn", user: body.user }, body.accessToken);
    return true;
  }

  async function post(path: string, body?: unknown): Promise<Response> {
    return fetch(path, {
      method: "POST",
      credentials: "same-origin",
      headers: body === undefined ? undefined : { "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  }

  // 백엔드는 리프레시 토큰을 쓸 때마다 바꾸고 로그인마다 하나만 살려 둔다. 같은 쿠키로 갱신이 두 번 동시에 나가면
  // 쿠키에 이미 밀려난 토큰이 남아 다음 갱신이 도난으로 판정될 수 있다. 이 탭 안에서는 진행 중인 갱신을 함께 기다리고,
  // 탭 사이에서는 잠금으로 줄을 세워 뒤의 탭이 앞의 탭이 바꾼 새 쿠키를 쓰게 한다.
  function refresh(): Promise<boolean> {
    refreshing ??= lock(async () => {
      try {
        if (await accept(await post("/auth/refresh"))) return true;
      } catch {
        // 연결 실패도 로그아웃 상태로 본다. 쿠키가 남아 있으면 다음 페이지 로드에서 다시 시도한다.
      }
      set({ status: "signedOut" }, null);
      return false;
    }).finally(() => {
      refreshing = null;
    });
    return refreshing;
  }

  async function send(request: Request, token: string | null): Promise<Response> {
    const headers = new Headers(request.headers);
    if (token) headers.set("Authorization", `Bearer ${token}`);
    return fetch(new Request(request, { headers }));
  }

  return {
    getState: () => state,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    refresh,
    async signInDev(name) {
      try {
        const response = await post("/auth/dev", { name });
        if (await accept(response)) return null;
        const error = (await response.json().catch(() => null)) as { message?: unknown } | null;
        return typeof error?.message === "string" ? error.message : "로그인하지 못했습니다.";
      } catch {
        return "서버에 연결하지 못했습니다.";
      }
    },
    async signOut() {
      set({ status: "signedOut" }, null);
      await post("/auth/logout").catch(() => undefined);
    },
    async discard() {
      accessToken = null;
      await post("/auth/logout").catch(() => undefined);
    },
    setUser(user) {
      if (state.status === "signedIn") set({ status: "signedIn", user }, accessToken);
    },
    async fetch(request) {
      if (refreshing) await refreshing;
      const retry = request.clone();
      const first = await send(request, accessToken);
      if (first.status !== 401) return first;
      return (await refresh()) ? send(retry, accessToken) : first;
    },
    async token() {
      if (refreshing) await refreshing;
      return accessToken;
    },
  };
}
