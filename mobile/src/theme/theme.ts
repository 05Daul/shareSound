import {
  fluidTokens,
  kindTokens,
  reducedMotionTokens,
  staticTokens,
  type AppDefinedToken,
} from "./tokens.generated";

/** 화면에 따라 정해지는 입력. 기종이 아니라 이 값들로만 배치한다. */
export type ThemeInput = {
  /** 창 너비(dp). 웹의 100vw에 해당한다. */
  width: number;
  /** 노치, 홈 바, 가로 화면의 카메라 자리. react-native-safe-area-context가 준다. */
  insets: { top: number; right: number; bottom: number; left: number };
  /** 움직임 줄이기 설정. 웹의 prefers-reduced-motion에 해당한다. */
  reduceMotion: boolean;
};

export type Kind = keyof typeof kindTokens;

type Fluid = { readonly min: number; readonly base: number; readonly vw: number; readonly max: number };

/** CSS clamp(min, base + vw, max)를 창 너비로 계산한다. 반올림해 글자와 크기가 소수점으로 흔들리지 않게 한다. */
export function resolveFluid(token: Fluid, width: number): number {
  return Math.round(Math.min(token.max, Math.max(token.min, token.base + (token.vw * width) / 100)));
}

/**
 * 앱에서 그대로 쓸 수 없는 토큰(appDefinedTokens)을 앱 방식으로 정한다. 토큰이 새로 생기면 여기에 없어서 타입 검사가 실패한다.
 * - 글꼴: 웹의 Noto Sans KR과 Bricolage Grotesque는 앱에 넣지 않았다. undefined는 시스템 글꼴이다(iOS는 한글도 시스템 글꼴).
 * - 여백과 안전 영역: CSS env(safe-area-inset-*) 대신 react-native-safe-area-context의 값을 쓴다.
 */
function appDefined(input: ThemeInput) {
  return {
    fontBody: undefined,
    fontDisplay: undefined,
    gutter: Math.max(staticTokens.space4, input.insets.left, input.insets.right),
    safeTop: input.insets.top,
    safeBottom: input.insets.bottom,
  } satisfies Record<AppDefinedToken, string | number | undefined>;
}

/** 토큰 파일과 화면 입력으로 앱의 테마를 만든다. 컴포넌트는 이 결과의 값만 쓴다. */
export function resolveTheme(input: ThemeInput) {
  const fluid = Object.fromEntries(
    Object.entries(fluidTokens).map(([name, token]) => [name, resolveFluid(token, input.width)]),
  ) as Record<keyof typeof fluidTokens, number>;
  const defined = appDefined(input);
  const durationFast: number = input.reduceMotion ? reducedMotionTokens.durationFast : staticTokens.durationFast;
  return {
    ...staticTokens,
    ...fluid,
    ...defined,
    durationFast,
    kinds: kindTokens,
    width: input.width,
    /** 본문 폭. 좌우 여백을 빼고 웹의 --content-max를 넘지 않는다. */
    contentWidth: Math.max(0, Math.min(input.width - defined.gutter * 2, staticTokens.contentMax)),
  };
}

export type Theme = ReturnType<typeof resolveTheme>;

/** 줄 높이. CSS line-height(배수)를 React Native의 dp로. */
export function lineHeightFor(fontSize: number, multiplier: number = staticTokens.lineHeight): number {
  return Math.round(fontSize * multiplier);
}
