import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative } from "node:path";
import { afterEach, describe, expect, it, vi } from "vitest";
import { API_ORIGIN, ENV_VARS, backendUrl, devLoginEnabled, siteUrl, socialLoginConfigured } from "./env";

// 테스트는 web/에서 돈다(vitest 실행 위치).
const WEB = process.cwd();
const ENV_FILE = "src/lib/env.ts";

function sourceFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return sourceFiles(path);
    return /\.(ts|tsx|mts|mjs)$/.test(name) ? [path] : [];
  });
}

function envNamesRead(source: string): string[] {
  return [...source.matchAll(/process\.env\.([A-Z0-9_]+)/g)].map((m) => m[1] ?? "");
}

describe("환경변수는 한 곳에서만 읽는다", () => {
  it("env.ts 밖의 코드는 process.env를 읽지 않는다", () => {
    const files = [...sourceFiles(join(WEB, "src")), join(WEB, "next.config.ts")]
      .map((f) => relative(WEB, f))
      .filter((f) => f !== ENV_FILE && !/\.test\.tsx?$/.test(f));
    const offenders = files.filter((f) => /process\.env\b/.test(readFileSync(join(WEB, f), "utf8")));
    expect(offenders, "환경변수는 src/lib/env.ts에 함수나 상수로 두고 가져다 쓴다").toEqual([]);
  });

  it("env.ts가 읽는 변수와 ENV_VARS 목록이 같다", () => {
    const read = new Set(envNamesRead(readFileSync(join(WEB, ENV_FILE), "utf8")));
    expect([...read].sort()).toEqual(ENV_VARS.map((v) => v.name).sort());
  });

  it("public 변수만 NEXT_PUBLIC_으로 시작한다(서버 전용 값이 브라우저 코드에 박히지 않게)", () => {
    for (const v of ENV_VARS) {
      expect(v.name.startsWith("NEXT_PUBLIC_"), v.name).toBe(v.scope === "public");
    }
  });

  it("docs/architecture.md의 환경변수 표가 ENV_VARS와 같다", () => {
    const docs = readFileSync(join(WEB, "..", "docs", "architecture.md"), "utf8");
    const section = docs.split("### 환경변수(웹)")[1]?.split("\n## ")[0] ?? "";
    const rows = [...section.matchAll(/^\| `([A-Z0-9_]+)` \| (server|public) \| `([^`]*)` \|/gm)].map((m) => ({
      name: m[1],
      scope: m[2],
      default: m[3],
    }));
    expect(rows).toEqual(ENV_VARS.map((v) => ({ name: v.name, scope: v.scope, default: v.default })));
  });
});

describe("값과 기본값", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("값이 없거나 비어 있으면 기본값을 쓴다", () => {
    vi.stubEnv("BACKEND_URL", "");
    vi.stubEnv("SITE_URL", "");
    expect(backendUrl()).toBe("http://localhost:8080");
    expect(siteUrl().toString()).toBe("http://localhost:3000/");
  });

  it("요청 때 읽으므로 값을 바꾸면 바로 반영된다", () => {
    vi.stubEnv("BACKEND_URL", "http://api.internal:9000");
    expect(backendUrl()).toBe("http://api.internal:9000");
  });

  it("개발용 로그인은 정확히 true일 때만 켜진다", () => {
    for (const [value, enabled] of [["true", true], ["TRUE", false], ["1", false], ["", false]] as const) {
      vi.stubEnv("DEV_LOGIN", value);
      expect(devLoginEnabled(), value).toBe(enabled);
    }
  });

  it("소셜 로그인 설정은 값이 있을 때만 있다고 본다", () => {
    vi.stubEnv("GOOGLE_CLIENT_ID", "id");
    vi.stubEnv("KAKAO_JS_KEY", "");
    expect(socialLoginConfigured()).toEqual({ google: true, kakao: false });
  });

  it("업로드 출처의 기본값", () => {
    expect(API_ORIGIN).toBe("http://localhost:8080");
  });
});
