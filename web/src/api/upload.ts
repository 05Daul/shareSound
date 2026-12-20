import type { Session } from "./session";

/**
 * 업로드 본문(최대 200MB)은 Next 프록시를 거치지 않고 브라우저가 백엔드로 바로 보낸다(백엔드 CORS가 허용한다).
 * 빌드 때 정해지는 값이라 바꾸면 다시 빌드한다. 업로드 외의 호출은 같은 출처의 /api를 쓴다.
 */
export const API_ORIGIN = process.env.NEXT_PUBLIC_API_ORIGIN ?? "http://localhost:8080";

export type UploadPath = "/api/tracks" | "/api/clips";

export type UploadOutcome = { status: "done" } | { status: "failed"; message: string } | { status: "canceled" };

type Sent = { status: number; body: string } | "network" | "canceled";

/** 남은 시간이 이보다 짧은 토큰은 보내기 전에 갱신한다. 큰 파일을 보내는 중에 401로 끊기지 않게 하려는 것이다. */
const EXPIRY_MARGIN_MS = 60_000;

function expiresSoon(token: string): boolean {
  try {
    const payload = token.split(".")[1] ?? "";
    const { exp } = JSON.parse(atob(payload.replace(/-/g, "+").replace(/_/g, "/"))) as { exp?: unknown };
    return typeof exp === "number" && exp * 1000 - Date.now() < EXPIRY_MARGIN_MS;
  } catch {
    return false; // 모양을 모르는 토큰은 그대로 보내고, 401이면 아래에서 갱신한다
  }
}

function send(url: string, form: FormData, token: string | null, onProgress: (ratio: number) => void, signal?: AbortSignal): Promise<Sent> {
  return new Promise((resolve) => {
    if (signal?.aborted) return resolve("canceled");
    const xhr = new XMLHttpRequest();
    const abort = () => xhr.abort();
    const done = (result: Sent) => {
      signal?.removeEventListener("abort", abort);
      resolve(result);
    };
    xhr.open("POST", url);
    if (token) xhr.setRequestHeader("Authorization", `Bearer ${token}`);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) onProgress(e.loaded / e.total);
    };
    xhr.onload = () => done({ status: xhr.status, body: xhr.responseText });
    xhr.onerror = () => done("network");
    xhr.onabort = () => done("canceled");
    signal?.addEventListener("abort", abort);
    xhr.send(form);
  });
}

function messageOf(status: number, body: string): string {
  try {
    const parsed = JSON.parse(body) as { message?: unknown };
    if (typeof parsed.message === "string" && parsed.message !== "") return parsed.message;
  } catch {
    // 본문이 JSON이 아니면(프록시 오류 페이지 등) 상태 코드로 알린다
  }
  return `업로드에 실패했습니다 (${status})`;
}

/**
 * multipart 업로드. fetch는 보내는 쪽 진행률을 주지 않아 XMLHttpRequest를 쓴다.
 * 토큰은 session의 메모리에서 읽고, 401이면 session의 갱신(탭 안팎에서 한 번만 일어남)을 거쳐 한 번만 다시 보낸다.
 * signal로 취소한다.
 */
export async function upload({
  path,
  form,
  session,
  onProgress = () => undefined,
  signal,
}: {
  path: UploadPath;
  form: FormData;
  session: Session;
  onProgress?: (ratio: number) => void;
  signal?: AbortSignal;
}): Promise<UploadOutcome> {
  const url = `${API_ORIGIN}${path}`;
  let token = await session.token();
  if (token && expiresSoon(token) && (await session.refresh())) token = await session.token();

  let sent = await send(url, form, token, onProgress, signal);
  if (sent !== "network" && sent !== "canceled" && sent.status === 401) {
    if (!(await session.refresh())) return { status: "failed", message: "로그인이 필요합니다. 다시 로그인해 주세요." };
    onProgress(0);
    sent = await send(url, form, await session.token(), onProgress, signal);
  }

  if (sent === "canceled") return { status: "canceled" };
  if (sent === "network") return { status: "failed", message: "서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요." };
  if (sent.status >= 200 && sent.status < 300) return { status: "done" };
  return { status: "failed", message: messageOf(sent.status, sent.body) };
}
