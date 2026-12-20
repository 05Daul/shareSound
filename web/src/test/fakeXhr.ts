import { vi } from "vitest";

type Handler = ((this: XMLHttpRequest, ev: ProgressEvent) => unknown) | null;

/**
 * 테스트용 XMLHttpRequest. 보낸 요청을 모아 두고, 테스트가 진행률, 응답, 실패를 직접 일으킨다.
 * FakeXhr.install()로 전역을 바꾸고 FakeXhr.next()로 다음에 보낸 요청을 기다린다.
 */
export class FakeXhr {
  static sent: FakeXhr[] = [];
  private static waiters: ((xhr: FakeXhr) => void)[] = [];
  private static taken = 0;

  static install() {
    FakeXhr.sent = [];
    FakeXhr.waiters = [];
    FakeXhr.taken = 0;
    vi.stubGlobal("XMLHttpRequest", FakeXhr);
  }

  /** 아직 꺼내지 않은 다음 요청. 없으면 보낼 때까지 기다린다. */
  static next(): Promise<FakeXhr> {
    const ready = FakeXhr.sent[FakeXhr.taken];
    if (ready) {
      FakeXhr.taken++;
      return Promise.resolve(ready);
    }
    return new Promise((resolve) => FakeXhr.waiters.push(resolve));
  }

  method = "";
  url = "";
  headers: Record<string, string> = {};
  body: FormData | null = null;
  aborted = false;
  status = 0;
  responseText = "";
  upload: { onprogress: Handler } = { onprogress: null };
  onload: Handler = null;
  onerror: Handler = null;
  onabort: Handler = null;

  open(method: string, url: string) {
    this.method = method;
    this.url = url;
  }

  setRequestHeader(name: string, value: string) {
    this.headers[name] = value;
  }

  send(body: FormData) {
    this.body = body;
    FakeXhr.sent.push(this);
    const waiter = FakeXhr.waiters.shift();
    if (waiter) {
      FakeXhr.taken++;
      waiter(this);
    }
  }

  abort() {
    this.aborted = true;
    this.fire(this.onabort);
  }

  progress(loaded: number, total: number) {
    this.upload.onprogress?.call(this as unknown as XMLHttpRequest, new ProgressEvent("progress", { lengthComputable: true, loaded, total }));
  }

  respond(status: number, body: unknown) {
    this.status = status;
    this.responseText = typeof body === "string" ? body : JSON.stringify(body);
    this.fire(this.onload);
  }

  fail() {
    this.fire(this.onerror);
  }

  private fire(handler: Handler) {
    handler?.call(this as unknown as XMLHttpRequest, new ProgressEvent("x"));
  }
}
