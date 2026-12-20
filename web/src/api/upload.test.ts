import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createSession, type Session } from "./session";
import { API_ORIGIN } from "@/lib/env";
import { upload } from "./upload";
import { FakeXhr } from "@/test/fakeXhr";

const user = { id: 1, name: "daul", avatarUrl: null };

/** /auth/refresh가 부를 때마다 새 토큰(t1, t2, ...)을 주는 세션. */
async function signedIn(tokens: string[] = ["t1", "t2", "t3"], refreshOk = true): Promise<{ session: Session; refreshes: () => number }> {
  let i = 0;
  const fetch = vi.fn(async (input: RequestInfo | URL) => {
    if (String(input) !== "/auth/refresh") return new Response(null, { status: 404 });
    const token = tokens[i++];
    return refreshOk || i === 1 ? Response.json({ accessToken: token, user }) : Response.json({ message: "x" }, { status: 401 });
  });
  const session = createSession({ initial: { status: "restoring" }, fetch, lock: (run) => run() });
  await session.refresh();
  return { session, refreshes: () => fetch.mock.calls.length };
}

function form() {
  const f = new FormData();
  f.append("audio", new Blob(["x"]), "a.mp3");
  return f;
}

beforeEach(() => FakeXhr.install());
afterEach(() => vi.unstubAllGlobals());

describe("upload", () => {
  it("백엔드로 바로 보내고 토큰을 붙이며, 진행률을 알린다", async () => {
    const { session } = await signedIn();
    const progress: number[] = [];
    const result = upload({ path: "/api/tracks", form: form(), session, onProgress: (r) => progress.push(r) });

    const xhr = await FakeXhr.next();
    expect(xhr.method).toBe("POST");
    expect(xhr.url).toBe(`${API_ORIGIN}/api/tracks`);
    expect(xhr.headers.Authorization).toBe("Bearer t1");
    xhr.progress(25, 100);
    xhr.progress(100, 100);
    xhr.respond(201, { id: 9 });

    expect(await result).toEqual({ status: "done" });
    expect(progress).toEqual([0.25, 1]);
  });

  it("취소하면 요청을 멈추고 canceled를 돌려준다", async () => {
    const { session } = await signedIn();
    const controller = new AbortController();
    const result = upload({ path: "/api/clips", form: form(), session, signal: controller.signal });

    const xhr = await FakeXhr.next();
    controller.abort();

    expect(await result).toEqual({ status: "canceled" });
    expect(xhr.aborted).toBe(true);
  });

  it("401이면 한 번 갱신하고 새 토큰으로 한 번만 다시 보낸다", async () => {
    const { session, refreshes } = await signedIn();
    const result = upload({ path: "/api/tracks", form: form(), session });

    (await FakeXhr.next()).respond(401, { message: "로그인이 필요합니다." });
    const retry = await FakeXhr.next();
    expect(retry.headers.Authorization).toBe("Bearer t2");
    retry.respond(201, {});

    expect(await result).toEqual({ status: "done" });
    expect(refreshes()).toBe(2); // 처음 로그인 1번 + 401 뒤 1번
    expect(FakeXhr.sent).toHaveLength(2);
  });

  it("다시 보낸 요청도 401이면 더 보내지 않고 실패한다", async () => {
    const { session } = await signedIn();
    const result = upload({ path: "/api/tracks", form: form(), session });

    (await FakeXhr.next()).respond(401, { message: "로그인이 필요합니다." });
    (await FakeXhr.next()).respond(401, { message: "로그인이 필요합니다." });

    expect(await result).toEqual({ status: "failed", message: "로그인이 필요합니다." });
    expect(FakeXhr.sent).toHaveLength(2);
  });

  it("갱신이 거절되면 다시 보내지 않고 로그인이 필요하다고 알린다", async () => {
    const { session } = await signedIn(["t1"], false);
    const result = upload({ path: "/api/tracks", form: form(), session });

    (await FakeXhr.next()).respond(401, { message: "로그인이 필요합니다." });

    expect(await result).toEqual({ status: "failed", message: "로그인이 필요합니다. 다시 로그인해 주세요." });
    expect(FakeXhr.sent).toHaveLength(1);
    expect(session.getState()).toEqual({ status: "signedOut" });
  });

  it.each([413, 400, 503])("서버 오류(%i)의 message를 그대로 전한다", async (status) => {
    const { session } = await signedIn();
    const result = upload({ path: "/api/clips", form: form(), session });
    (await FakeXhr.next()).respond(status, { message: `서버 문구 ${status}` });
    expect(await result).toEqual({ status: "failed", message: `서버 문구 ${status}` });
  });

  it("본문이 JSON이 아니면 상태 코드로 알리고, 연결 실패는 연결 실패로 알린다", async () => {
    const { session } = await signedIn();
    const first = upload({ path: "/api/clips", form: form(), session });
    (await FakeXhr.next()).respond(502, "<html>bad gateway</html>");
    expect(await first).toEqual({ status: "failed", message: "업로드에 실패했습니다 (502)" });

    const second = upload({ path: "/api/clips", form: form(), session });
    (await FakeXhr.next()).fail();
    expect(await second).toEqual({ status: "failed", message: "서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요." });
  });

  it("만료가 1분 안으로 남은 토큰은 보내기 전에 갱신한다", async () => {
    const soon = (exp: number) => `h.${btoa(JSON.stringify({ exp: Math.floor(exp / 1000) }))}.s`;
    const fresh = soon(Date.now() + 15 * 60_000);
    const { session, refreshes } = await signedIn([soon(Date.now() + 10_000), fresh]);
    const result = upload({ path: "/api/tracks", form: form(), session });

    const xhr = await FakeXhr.next();
    expect(xhr.headers.Authorization).toBe(`Bearer ${fresh}`);
    xhr.respond(201, {});

    expect(await result).toEqual({ status: "done" });
    expect(refreshes()).toBe(2);
    expect(FakeXhr.sent).toHaveLength(1);
  });
});
