import createClient from "openapi-fetch";
import { describe, expect, it } from "vitest";
import type { paths } from "./schema";
import { createSession, type Lock } from "./session";

const user = { id: 1, name: "daul", avatarUrl: null };

/**
 * 웹 서버(/auth/*)와 백엔드를 흉내 낸다. 규칙은 실제 백엔드와 같다: 리프레시 토큰은 쓸 때마다 바뀌고,
 * 이미 쓴 토큰이 다시 오면 그 사용자의 토큰을 모두 폐기한다. 쿠키 저장소는 브라우저처럼 탭끼리 공유한다.
 */
function world() {
  let seq = 0;
  let cookie: string | null = "r0";
  const live = new Set(["r0"]);
  const used = new Set<string>();
  const accessTokens = new Set<string>();
  const stats = { refreshes: 0, revokedAll: false };

  const fetch = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const request = input instanceof Request ? input : new Request(new URL(String(input), "http://localhost"), init);
    // 응답이 오기 전에 다른 요청이 끼어들 수 있게 한 박자 쉰다.
    await new Promise((r) => setTimeout(r, 5));
    const path = new URL(request.url).pathname;

    if (path === "/auth/refresh") {
      stats.refreshes++;
      const sent = cookie;
      if (!sent) return Response.json({ message: "로그인이 필요합니다." }, { status: 401 });
      if (used.has(sent)) {
        stats.revokedAll = true;
        live.clear();
        cookie = null;
        return Response.json({ message: "이미 사용된 리프레시 토큰입니다." }, { status: 401 });
      }
      if (!live.has(sent)) {
        cookie = null;
        return Response.json({ message: "리프레시 토큰이 올바르지 않습니다." }, { status: 401 });
      }
      // 토큰을 확인하는 순간 폐기한다. 새 쿠키는 응답이 도착해야 브라우저에 저장된다.
      live.delete(sent);
      used.add(sent);
      const next = `r${++seq}`;
      live.add(next);
      await new Promise((r) => setTimeout(r, 5));
      cookie = next;
      const accessToken = `a${seq}`;
      accessTokens.add(accessToken);
      return Response.json({ accessToken, user });
    }
    if (path === "/auth/logout") {
      if (cookie) live.delete(cookie);
      cookie = null;
      return new Response(null, { status: 204 });
    }
    if (path === "/api/me") {
      const token = request.headers.get("authorization")?.replace("Bearer ", "");
      if (!token || !accessTokens.has(token)) return Response.json({ message: "로그인이 필요합니다." }, { status: 401 });
      return Response.json({ ...user, createdAt: "2026-01-01T00:00:00Z", trackCount: 0, clipCount: 0 });
    }
    return new Response(null, { status: 404 });
  };

  /** 액세스 토큰이 모두 만료된 것처럼 만든다. */
  const expireAccessTokens = () => accessTokens.clear();
  return { fetch, stats, expireAccessTokens, cookie: () => cookie };
}

/** navigator.locks처럼 같은 이름의 잠금을 한 줄로 세운다(탭 사이 공유). */
function sharedLock(): Lock {
  let tail: Promise<unknown> = Promise.resolve();
  return <T,>(run: () => Promise<T>) => {
    const result = tail.then(run);
    tail = result.catch(() => undefined);
    return result;
  };
}

function tab(w: ReturnType<typeof world>, lock: Lock) {
  const session = createSession({ initial: { status: "restoring" }, fetch: w.fetch, lock });
  const api = createClient<paths>({ baseUrl: "http://localhost", fetch: session.fetch });
  return { session, api };
}

describe("session", () => {
  it("쿠키로 되살리면 로그인 상태가 되고 인증이 필요한 호출에 토큰을 붙인다", async () => {
    const w = world();
    const { session, api } = tab(w, sharedLock());
    expect(await session.refresh()).toBe(true);
    expect(session.getState()).toEqual({ status: "signedIn", user });

    const { response } = await api.GET("/api/me");
    expect(response.status).toBe(200);
  });

  it("동시에 여러 번 되살려도 갱신은 한 번이다(개발 모드의 이중 effect 포함)", async () => {
    const w = world();
    const { session } = tab(w, sharedLock());
    const results = await Promise.all([session.refresh(), session.refresh(), session.refresh()]);
    expect(results).toEqual([true, true, true]);
    expect(w.stats.refreshes).toBe(1);
  });

  it("토큰이 만료된 채 여러 요청이 동시에 401을 받아도 갱신은 한 번이고, 모두 성공하며 로그아웃되지 않는다", async () => {
    const w = world();
    const { session, api } = tab(w, sharedLock());
    await session.refresh();
    w.expireAccessTokens();

    const results = await Promise.all(Array.from({ length: 6 }, () => api.GET("/api/me")));

    expect(results.map((r) => r.response.status)).toEqual([200, 200, 200, 200, 200, 200]);
    expect(w.stats.refreshes).toBe(2); // 처음 되살리기 1번 + 만료 뒤 1번
    expect(w.stats.revokedAll).toBe(false);
    expect(session.getState().status).toBe("signedIn");
  });

  it("두 탭이 같은 쿠키로 동시에 갱신해도 서로를 로그아웃시키지 않는다", async () => {
    const w = world();
    const lock = sharedLock();
    const a = tab(w, lock);
    const b = tab(w, lock);

    const results = await Promise.all([a.session.refresh(), b.session.refresh()]);

    expect(results).toEqual([true, true]);
    expect(w.stats.revokedAll).toBe(false);
    expect(a.session.getState().status).toBe("signedIn");
    expect(b.session.getState().status).toBe("signedIn");
  });

  it("갱신이 거절되면 로그아웃 상태가 되고 원래 401을 돌려준다", async () => {
    const w = world();
    const { session, api } = tab(w, sharedLock());
    await session.refresh();
    await session.signOut();
    w.expireAccessTokens();

    const { response } = await api.GET("/api/me");
    expect(response.status).toBe(401);
    expect(session.getState()).toEqual({ status: "signedOut" });
  });

  it("로그아웃하면 메모리의 토큰을 버리고 쿠키를 지운다", async () => {
    const w = world();
    const { session, api } = tab(w, sharedLock());
    await session.refresh();
    await session.signOut();

    expect(session.getState()).toEqual({ status: "signedOut" });
    expect(w.cookie()).toBeNull();
    expect((await api.GET("/api/me")).response.status).toBe(401);
  });

  it("계정을 지운 뒤의 discard는 쿠키와 토큰을 버리고, 화면이 튀지 않게 상태는 그대로 둔다", async () => {
    const w = world();
    const { session } = tab(w, sharedLock());
    await session.refresh();
    await session.discard();

    expect(w.cookie()).toBeNull();
    expect(await session.token()).toBeNull();
    expect(session.getState()).toEqual({ status: "signedIn", user });
  });

  it("되살리기에 실패하면(쿠키 없음) 로그아웃 상태가 된다", async () => {
    const w = world();
    await w.fetch("/auth/logout", { method: "POST" });
    const { session } = tab(w, sharedLock());
    expect(await session.refresh()).toBe(false);
    expect(session.getState()).toEqual({ status: "signedOut" });
  });

  it("setUser는 로그인 상태의 사용자만 바꾸고 토큰은 그대로 둔다", async () => {
    const w = world();
    const { session, api } = tab(w, sharedLock());
    await session.refresh();
    let notified = 0;
    session.subscribe(() => notified++);

    session.setUser({ id: 1, name: "새 이름", avatarUrl: "/api/users/1/avatar?v=b" });

    expect(session.getState()).toEqual({ status: "signedIn", user: { id: 1, name: "새 이름", avatarUrl: "/api/users/1/avatar?v=b" } });
    expect(notified).toBe(1);
    expect((await api.GET("/api/me")).response.status).toBe(200);
    expect(w.stats.refreshes).toBe(1);
  });

  it("로그아웃 상태에서는 setUser가 로그인시키지 않는다", async () => {
    const w = world();
    const { session } = tab(w, sharedLock());
    await session.refresh();
    await session.signOut();
    session.setUser(user);
    expect(session.getState()).toEqual({ status: "signedOut" });
  });
});
