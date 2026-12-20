// @vitest-environment node
import { NextRequest } from "next/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { POST as devLogin } from "./dev/route";
import { POST as logout } from "./logout/route";
import { POST as refresh } from "./refresh/route";

const user = { id: 7, name: "daul", avatarUrl: null };

/** 백엔드 대신 응답한다. 받은 요청을 기록한다. */
function backend(reply: (path: string, body: unknown) => Response) {
  const calls: { path: string; body: unknown }[] = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      const path = new URL(url).pathname;
      const body: unknown = JSON.parse(String(init.body));
      calls.push({ path, body });
      return reply(path, body);
    }),
  );
  return calls;
}

function post(path: string, { cookie, body }: { cookie?: string; body?: unknown } = {}) {
  return new NextRequest(`http://localhost:3000${path}`, {
    method: "POST",
    headers: cookie ? { cookie: `ss_refresh=${cookie}` } : {},
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

const issued = (refreshToken: string) => Response.json({ accessToken: "access-1", refreshToken, user });

beforeEach(() => {
  vi.stubEnv("BACKEND_URL", "http://backend.test");
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe("/auth/dev", () => {
  it("DEV_LOGIN이 꺼져 있으면 404이고 백엔드를 부르지 않는다", async () => {
    const calls = backend(() => issued("r1"));
    const res = await devLogin(post("/auth/dev", { body: { name: "daul" } }));
    expect(res.status).toBe(404);
    expect(calls).toHaveLength(0);
  });

  it("DEV_LOGIN=true가 아니면(예: 1) 닫혀 있다", async () => {
    vi.stubEnv("DEV_LOGIN", "1");
    backend(() => issued("r1"));
    expect((await devLogin(post("/auth/dev", { body: { name: "daul" } }))).status).toBe(404);
  });

  it("켜져 있으면 리프레시 토큰을 본문에서 빼고 httpOnly 쿠키로만 내린다", async () => {
    vi.stubEnv("DEV_LOGIN", "true");
    const calls = backend(() => issued("refresh-secret"));
    const res = await devLogin(post("/auth/dev", { body: { name: " daul " } }));

    expect(res.status).toBe(200);
    const text = await res.text();
    expect(text).not.toContain("refresh-secret");
    expect(JSON.parse(text)).toEqual({ accessToken: "access-1", user });
    const cookie = res.headers.get("set-cookie") ?? "";
    expect(cookie).toContain("ss_refresh=refresh-secret");
    expect(cookie).toMatch(/HttpOnly/i);
    expect(cookie).toMatch(/SameSite=lax/i);
    expect(cookie).toMatch(/Path=\//);
    expect(res.headers.get("cache-control")).toBe("no-store");
    expect(calls).toEqual([{ path: "/api/auth/dev", body: { name: "daul" } }]);
  });

  it("운영(NODE_ENV=production)에서는 쿠키에 Secure를 단다", async () => {
    vi.stubEnv("DEV_LOGIN", "true");
    vi.stubEnv("NODE_ENV", "production");
    backend(() => issued("r1"));
    const res = await devLogin(post("/auth/dev", { body: { name: "daul" } }));
    expect(res.headers.get("set-cookie")).toMatch(/Secure/);
  });

  it("백엔드 오류는 상태와 문구를 그대로 전하고 쿠키를 만들지 않는다", async () => {
    vi.stubEnv("DEV_LOGIN", "true");
    backend(() => Response.json({ message: "이름이 너무 깁니다." }, { status: 400 }));
    const res = await devLogin(post("/auth/dev", { body: { name: "x" } }));
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual({ message: "이름이 너무 깁니다." });
    expect(res.headers.get("set-cookie")).toBeNull();
  });
});

describe("/auth/refresh", () => {
  it("쿠키의 토큰으로 갱신하고 새 토큰으로 쿠키를 바꾼다", async () => {
    const calls = backend(() => issued("r2"));
    const res = await refresh(post("/auth/refresh", { cookie: "r1" }));

    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ accessToken: "access-1", user });
    expect(res.headers.get("set-cookie")).toContain("ss_refresh=r2");
    expect(calls).toEqual([{ path: "/api/auth/refresh", body: { refreshToken: "r1" } }]);
  });

  it("쿠키가 없으면 백엔드를 부르지 않고 401", async () => {
    const calls = backend(() => issued("r2"));
    expect((await refresh(post("/auth/refresh"))).status).toBe(401);
    expect(calls).toHaveLength(0);
  });

  it("백엔드가 거절하면 401을 전하고 쿠키를 지운다", async () => {
    backend(() => Response.json({ message: "이미 사용된 리프레시 토큰입니다." }, { status: 401 }));
    const res = await refresh(post("/auth/refresh", { cookie: "old" }));
    expect(res.status).toBe(401);
    expect(res.headers.get("set-cookie")).toMatch(/ss_refresh=;.*Max-Age=0/);
  });

  it("백엔드가 5xx면 쿠키를 지우지 않는다(잠깐의 장애로 로그아웃시키지 않는다)", async () => {
    backend(() => Response.json({ message: "x" }, { status: 503 }));
    const res = await refresh(post("/auth/refresh", { cookie: "r1" }));
    expect(res.status).toBe(503);
    expect(res.headers.get("set-cookie")).toBeNull();
  });
});

describe("/auth/logout", () => {
  it("백엔드에 토큰을 보내 폐기하고 쿠키를 지운다", async () => {
    const calls = backend(() => new Response(null, { status: 204 }));
    const res = await logout(post("/auth/logout", { cookie: "r1" }));
    expect(res.status).toBe(204);
    expect(res.headers.get("set-cookie")).toMatch(/ss_refresh=;.*Max-Age=0/);
    expect(calls).toEqual([{ path: "/api/auth/logout", body: { refreshToken: "r1" } }]);
  });

  it("백엔드가 실패해도 쿠키는 지운다", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("down")));
    const res = await logout(post("/auth/logout", { cookie: "r1" }));
    expect(res.status).toBe(204);
    expect(res.headers.get("set-cookie")).toMatch(/Max-Age=0/);
  });
});
