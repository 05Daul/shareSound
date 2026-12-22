import { execFileSync, spawnSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

// 토큰 생성기(scripts/gen-tokens.mjs)를 실제로 실행해 결과 파일을 본다.
const SCRIPT = join(__dirname, "../../scripts/gen-tokens.mjs");

let dir: string;
beforeEach(() => {
  dir = mkdtempSync(join(tmpdir(), "tokens-"));
});
afterEach(() => {
  rmSync(dir, { recursive: true, force: true });
});

function run(css: string, ...extra: string[]) {
  const input = join(dir, "tokens.css");
  const output = join(dir, "tokens.generated.ts");
  writeFileSync(input, css);
  const result = spawnSync(process.execPath, [SCRIPT, "--input", input, "--output", output, ...extra], { encoding: "utf8" });
  return { status: result.status, stderr: result.stderr, output };
}

/** 생성된 TS 파일에서 export const 이름 = {...} as const; 의 JSON을 꺼낸다. */
function exported(file: string, name: string): unknown {
  const m = new RegExp(`export const ${name} = ([\\s\\S]*?) as const;`).exec(readFileSync(file, "utf8"));
  if (!m?.[1]) throw new Error(`${name}이 없습니다`);
  return JSON.parse(m[1]);
}

const CSS = `
/* 주석은 무시한다 */
:root {
  color-scheme: dark;
  --color-bg: #0E1116;
  --color-overlay: rgb(0 0 0 / 0.55);
  --color-focus: var(--color-bg);
  --space-4: 1rem;
  --accent-bar: 3px;
  --duration-fast: 120ms;
  --line-height: 1.5;
  --poster-ratio: 9 / 16;
  --text-md: clamp(0.9375rem, 0.9rem + 0.2vw, 1rem);
  --cover-lg: clamp(7rem, 30vw, 11rem);
  --border: 1px solid var(--color-bg);
  --font-body: "Noto Sans KR", system-ui, sans-serif;
  --gutter: max(var(--space-4), env(safe-area-inset-left));
}
[data-kind="audio"] { --accent: var(--color-bg); }
@media (prefers-reduced-motion: reduce) {
  :root { --duration-fast: 0ms; }
}
`;

describe("gen-tokens", () => {
  it("CSS 값을 앱 값으로 바꾼다(rem은 16배, var는 풀고, rgb는 rgba로)", () => {
    const { status, output } = run(CSS);
    expect(status).toBe(0);
    expect(exported(output, "staticTokens")).toEqual({
      colorBg: "#0e1116",
      colorOverlay: "rgba(0, 0, 0, 0.55)",
      colorFocus: "#0e1116",
      space4: 16,
      accentBar: 3,
      durationFast: 120,
      lineHeight: 1.5,
      posterRatio: 0.5625,
      border: { width: 1, style: "solid", color: "#0e1116" },
    });
  });

  it("clamp는 너비로 계산할 수 있게 나눠 둔다", () => {
    const { output } = run(CSS);
    expect(exported(output, "fluidTokens")).toEqual({
      textMd: { min: 15, base: 14.4, vw: 0.2, max: 16 },
      coverLg: { min: 112, base: 0, vw: 30, max: 176 },
    });
  });

  it("종류별 강조색과 움직임 줄이기 값을 따로 모은다", () => {
    const { output } = run(CSS);
    expect(exported(output, "kindTokens")).toEqual({ audio: { accent: "#0e1116" } });
    expect(exported(output, "reducedMotionTokens")).toEqual({ durationFast: 0 });
  });

  it("앱이 쓸 수 없는 값(글꼴 목록, env())은 원문과 함께 appDefined로 모은다", () => {
    const { output } = run(CSS);
    expect(exported(output, "appDefinedTokens")).toEqual({
      fontBody: '"Noto Sans KR", system-ui, sans-serif',
      gutter: "max(var(--space-4), env(safe-area-inset-left))",
    });
  });

  it("옮기는 방법을 정하지 않은 블록이 있으면 실패한다(조용히 빠지지 않게)", () => {
    const { status, stderr } = run(`${CSS}\n@media (min-width: 40rem) { :root { --space-4: 2rem; } }`);
    expect(status).toBe(1);
    expect(stderr).toContain("@media (min-width: 40rem)");
  });

  it("없는 변수를 참조하면 실패한다", () => {
    const { status, stderr } = run(":root { --a: var(--missing); }");
    expect(status).toBe(1);
    expect(stderr).toContain("--missing");
  });

  it("--check는 생성 파일이 같으면 통과하고, 다르거나 없으면 실패한다", () => {
    expect(run(CSS, "--check").status).toBe(1); // 아직 없음
    expect(run(CSS).status).toBe(0);
    expect(run(CSS, "--check").status).toBe(0);
    const changed = run(CSS.replace("#0E1116", "#111111"), "--check");
    expect(changed.status).toBe(1);
    expect(changed.stderr).toContain("npm run gen:tokens");
  });

  it("커밋된 앱 토큰이 웹 tokens.css와 같다", () => {
    const cwd = join(__dirname, "../..");
    expect(() => execFileSync(process.execPath, [SCRIPT, "--check"], { cwd, stdio: "pipe" })).not.toThrow();
  });
});
