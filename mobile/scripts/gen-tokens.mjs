// 웹 디자인 토큰(web/src/styles/tokens.css)에서 앱의 토큰 파일(src/theme/tokens.generated.ts)을 만든다.
// 원본은 tokens.css 하나다. 값을 바꾸려면 tokens.css를 고치고 `npm run gen:tokens`로 다시 만든다.
//
//   node scripts/gen-tokens.mjs            생성 파일을 다시 쓴다
//   node scripts/gen-tokens.mjs --check    생성 파일이 tokens.css와 다르면 실패한다(CI)
//   --input <css> --output <ts>            경로를 바꾼다(테스트용)
//
// 바꾸는 규칙(React Native에는 CSS 단위가 없어 숫자는 dp다. 1rem = 16):
//   #hex, rgb()            색 문자열(rgb는 rgba(r, g, b, a)로)
//   rem, px, ms, 단위 없음  숫자
//   a / b                  비율 숫자
//   clamp(최소, 식, 최대)   너비에 따라 변하는 값. 식은 rem, px, vw의 합. 앱이 화면 너비로 계산한다
//   <굵기> <모양> <색>      테두리 { width, style, color }
//   var(--x)               --x의 값으로 바꾼 뒤 위 규칙을 적용
// 이 밖의 값(env(), max(), 글꼴 목록)은 앱이 쓸 수 없어 appDefined로 모은다. 앱은 src/theme에서 이 값을 정해야
// 타입 검사를 통과한다(새 값이 생기면 앱이 정할 때까지 typecheck가 실패한다).
import { readFileSync, writeFileSync } from "node:fs";

const REM = 16;

function parseArgs(argv) {
  const args = { check: false, input: "../web/src/styles/tokens.css", output: "src/theme/tokens.generated.ts" };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--check") args.check = true;
    else if (a === "--input") args.input = argv[++i];
    else if (a === "--output") args.output = argv[++i];
    else throw new Error(`알 수 없는 인자: ${a}`);
  }
  return args;
}

/** 주석을 지우고 최상위 블록(선택자 { ... })을 나눈다. @media 안의 블록은 children에 담는다. */
function parseBlocks(css) {
  const text = css.replace(/\/\*[\s\S]*?\*\//g, "");
  const blocks = [];
  const stack = [{ children: blocks }];
  let buffer = "";
  for (const ch of text) {
    if (ch === "{") {
      const block = { selector: buffer.trim(), body: "", children: [] };
      stack.at(-1).children.push(block);
      stack.push(block);
      buffer = "";
    } else if (ch === "}") {
      const block = stack.pop();
      if (stack.length === 0) throw new Error("괄호 짝이 맞지 않습니다.");
      block.body += buffer;
      buffer = "";
    } else {
      buffer += ch;
      if (ch === ";" && stack.length > 1) {
        stack.at(-1).body += buffer;
        buffer = "";
      }
    }
  }
  if (stack.length !== 1) throw new Error("괄호 짝이 맞지 않습니다.");
  return blocks;
}

/** 블록 본문의 사용자 정의 속성(--이름: 값)만. color-scheme 같은 일반 속성은 앱 설정이 맡으므로 건너뛴다. */
function declarations(body) {
  const out = new Map();
  for (const part of body.split(";")) {
    const m = /^\s*--([a-z0-9-]+)\s*:\s*([\s\S]+?)\s*$/i.exec(part);
    if (m) out.set(m[1], m[2].replace(/\s+/g, " "));
  }
  return out;
}

const camel = (name) => name.replace(/-([a-z0-9])/g, (_, c) => c.toUpperCase());
const round = (n) => Number(n.toFixed(4));

/** var(--x)를 x의 원문 값으로 바꾼다. var(--x, 기본값)의 기본값은 쓰지 않는다(이름이 없으면 실패). */
function substitute(value, vars, seen = []) {
  return value.replace(/var\(\s*--([a-z0-9-]+)\s*(?:,[^)]*)?\)/gi, (_, name) => {
    if (seen.includes(name)) throw new Error(`순환 참조: --${[...seen, name].join(" → --")}`);
    const raw = vars.get(name);
    if (raw === undefined) throw new Error(`정의되지 않은 변수: --${name}`);
    return substitute(raw, vars, [...seen, name]);
  });
}

function length(v) {
  const m = /^(-?\d*\.?\d+)(rem|px)?$/.exec(v);
  if (!m) return null;
  const n = Number(m[1]);
  return m[2] === "rem" ? round(n * REM) : m[2] === "px" || n === 0 ? n : null;
}

function color(v) {
  if (/^#[0-9a-f]{3,8}$/i.test(v) || v === "transparent") return v.toLowerCase();
  const m = /^rgba?\(\s*(\d+)[\s,]+(\d+)[\s,]+(\d+)\s*(?:[/,]\s*(\d*\.?\d+))?\s*\)$/i.exec(v);
  if (!m) return null;
  return `rgba(${m[1]}, ${m[2]}, ${m[3]}, ${m[4] ?? 1})`;
}

/** clamp(최소, 식, 최대). 식은 "1rem + 0.4vw", "30vw"처럼 rem, px, vw 항의 합이다. */
function fluid(v) {
  const m = /^clamp\(([^,]+),([^,]+),([^,]+)\)$/.exec(v);
  if (!m) return null;
  const min = length(m[1].trim());
  const max = length(m[3].trim());
  if (min === null || max === null) return null;
  let base = 0;
  let vw = 0;
  const terms = m[2].replace(/\s+/g, "").replace(/-/g, "+-").split("+").filter(Boolean);
  for (const term of terms) {
    const t = /^(-?\d*\.?\d+)(rem|px|vw)$/.exec(term);
    if (!t) return null;
    const n = Number(t[1]);
    if (t[2] === "vw") vw += n;
    else base += t[2] === "rem" ? n * REM : n;
  }
  return { min, base: round(base), vw: round(vw), max };
}

/** 값 하나를 앱 값으로. 바꿀 수 없으면 null. */
function convert(raw, vars) {
  const v = substitute(raw, vars).trim();
  if (/^-?\d*\.?\d+ms$/.test(v)) return { kind: "static", value: Number(v.slice(0, -2)) };
  const len = length(v);
  if (len !== null) return { kind: "static", value: len };
  if (/^-?\d*\.?\d+$/.test(v)) return { kind: "static", value: Number(v) };
  const ratio = /^(\d*\.?\d+)\s*\/\s*(\d*\.?\d+)$/.exec(v);
  if (ratio) return { kind: "static", value: round(Number(ratio[1]) / Number(ratio[2])) };
  const c = color(v);
  if (c !== null) return { kind: "static", value: c };
  const f = fluid(v);
  if (f !== null) return { kind: "fluid", value: f };
  const border = /^(\S+) (solid|dashed|dotted) (.+)$/.exec(v);
  if (border) {
    const width = length(border[1]);
    const borderColor = color(border[3]);
    if (width !== null && borderColor !== null) return { kind: "static", value: { width, style: border[2], color: borderColor } };
  }
  return null;
}

/** tokens.css를 읽어 생성 파일의 내용을 만든다. 모르는 블록이 있으면 실패해 조용히 빠지지 않게 한다. */
function generate(css) {
  const blocks = parseBlocks(css);
  const root = new Map();
  const kinds = new Map();
  let reducedMotion = new Map();
  for (const block of blocks) {
    const kind = /^\[data-kind="([a-z]+)"\]$/.exec(block.selector);
    if (block.selector === ":root") for (const [k, v] of declarations(block.body)) root.set(k, v);
    else if (kind) kinds.set(kind[1], declarations(block.body));
    else if (block.selector === "@media (prefers-reduced-motion: reduce)") {
      for (const child of block.children) {
        if (child.selector !== ":root") throw new Error(`모르는 선택자: ${block.selector} ${child.selector}`);
        reducedMotion = declarations(child.body);
      }
    } else throw new Error(`앱으로 옮기는 방법을 정하지 않은 블록: ${block.selector}`);
  }

  const statics = {};
  const fluids = {};
  const appDefined = {};
  for (const [name, raw] of root) {
    const converted = convert(raw, root);
    if (converted === null) appDefined[camel(name)] = raw;
    else if (converted.kind === "fluid") fluids[camel(name)] = converted.value;
    else statics[camel(name)] = converted.value;
  }
  const convertAll = (decls) => {
    const out = {};
    for (const [name, raw] of decls) {
      const converted = convert(raw, root);
      if (converted?.kind !== "static") throw new Error(`앱에서 바꿀 수 없는 값: --${name}: ${raw}`);
      out[camel(name)] = converted.value;
    }
    return out;
  };
  const kindTokens = Object.fromEntries([...kinds].map(([k, decls]) => [k, convertAll(decls)]));
  const reduced = convertAll(reducedMotion);

  const json = (value) => JSON.stringify(value, null, 2);
  return `// 생성 파일이다. 고치지 않는다. 원본: web/src/styles/tokens.css, 다시 만들기: npm run gen:tokens
// 숫자는 dp(1rem = 16)다. 컴포넌트는 이 파일을 직접 쓰지 않고 src/theme의 useTheme()를 쓴다.

/** 그대로 쓰는 값. */
export const staticTokens = ${json(statics)} as const;

/** 화면 너비에 따라 변하는 값(CSS clamp). 값 = min(max, max(min, base + vw * 화면 너비 / 100)). */
export const fluidTokens = ${json(fluids)} as const;

/** 종류별 강조색(CSS [data-kind]). */
export const kindTokens = ${json(kindTokens)} as const;

/** 움직임 줄이기를 켠 사용자에게 덮어쓰는 값(CSS prefers-reduced-motion). */
export const reducedMotionTokens = ${json(reduced)} as const;

/** 앱에서 그대로 쓸 수 없어 src/theme에서 정하는 값. 원래 CSS 값을 적어 둔다. */
export const appDefinedTokens = ${json(appDefined)} as const;

export type AppDefinedToken = keyof typeof appDefinedTokens;
`;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const content = generate(readFileSync(args.input, "utf8"));
  if (!args.check) {
    writeFileSync(args.output, content);
    console.log(`${args.output}를 만들었습니다.`);
    return;
  }
  let current = null;
  try {
    current = readFileSync(args.output, "utf8");
  } catch {
    // 파일이 없으면 아래에서 다르다고 알린다.
  }
  if (current !== content) {
    console.error(`${args.output}가 ${args.input}와 다릅니다. \`npm run gen:tokens\`로 다시 만들어 함께 커밋하세요.`);
    process.exit(1);
  }
  console.log("디자인 토큰이 tokens.css와 같습니다.");
}

try {
  main();
} catch (e) {
  console.error(`토큰을 만들지 못했습니다: ${e instanceof Error ? e.message : String(e)}`);
  process.exit(1);
}
