import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { DEFAULT_API_ORIGIN, normalizeOrigin } from "./env";

describe("normalizeOrigin", () => {
  it("비어 있으면 기본값", () => {
    expect(normalizeOrigin(undefined)).toBe(DEFAULT_API_ORIGIN);
    expect(normalizeOrigin("  ")).toBe("http://localhost:8080");
  });

  it("끝의 /와 앞뒤 공백을 지운다", () => {
    expect(normalizeOrigin(" https://api.example.com/ ")).toBe("https://api.example.com");
    expect(normalizeOrigin("http://192.168.0.10:8280//")).toBe("http://192.168.0.10:8280");
  });

  it("출처가 아닌 값은 실행하자마자 실패한다", () => {
    expect(() => normalizeOrigin("localhost:8080")).toThrow("EXPO_PUBLIC_API_ORIGIN");
    expect(() => normalizeOrigin("http://localhost:8080/api")).toThrow();
    expect(() => normalizeOrigin("ftp://example.com")).toThrow();
  });
});

describe("환경변수를 읽는 곳", () => {
  function sources(dir: string): string[] {
    return readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
      const path = join(dir, e.name);
      if (e.isDirectory()) return sources(path);
      return /\.tsx?$/.test(e.name) && !/\.test\.tsx?$/.test(e.name) ? [path] : [];
    });
  }

  it("src/lib/env.ts 한 곳뿐이다", () => {
    const root = join(__dirname, "..");
    const readers = sources(root)
      .filter((file) => readFileSync(file, "utf8").includes("process.env"))
      .map((file) => relative(root, file));
    expect(readers).toEqual(["lib/env.ts"]);
  });
});
