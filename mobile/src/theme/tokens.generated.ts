// 생성 파일이다. 고치지 않는다. 원본: web/src/styles/tokens.css, 다시 만들기: npm run gen:tokens
// 숫자는 dp(1rem = 16)다. 컴포넌트는 이 파일을 직접 쓰지 않고 src/theme의 useTheme()를 쓴다.

/** 그대로 쓰는 값. */
export const staticTokens = {
  "colorBg": "#0e1116",
  "colorPanel": "#171b23",
  "colorSurface": "#10141b",
  "colorLine": "#262c38",
  "colorInk": "#eef1f6",
  "colorMuted": "#8e97a8",
  "colorAudio": "#3ddbc4",
  "colorVideo": "#ff5d73",
  "colorOnAccent": "#0e1116",
  "colorBlack": "#000",
  "colorOverlay": "rgba(0, 0, 0, 0.55)",
  "colorFocus": "#eef1f6",
  "textXs": 12,
  "textSm": 14,
  "weightRegular": 400,
  "weightMedium": 500,
  "weightBold": 700,
  "lineHeight": 1.5,
  "space1": 4,
  "space2": 8,
  "space3": 12,
  "space4": 16,
  "space5": 24,
  "space6": 32,
  "space7": 48,
  "radiusSm": 6,
  "radiusMd": 12,
  "radiusLg": 16,
  "radiusPill": 999,
  "border": {
    "width": 1,
    "style": "solid",
    "color": "#262c38"
  },
  "accentBar": 3,
  "contentMax": 736,
  "tapMin": 44,
  "posterRatio": 0.5625,
  "posterMin": 152,
  "waveHeight": 28,
  "waveBar": 3,
  "waveGap": 2,
  "waveMin": 0.12,
  "progressHeight": 8,
  "coverSm": 56,
  "avatarSm": 24,
  "avatarLg": 80,
  "durationFast": 120
} as const;

/** 화면 너비에 따라 변하는 값(CSS clamp). 값 = min(max, max(min, base + vw * 화면 너비 / 100)). */
export const fluidTokens = {
  "textMd": {
    "min": 15,
    "base": 14.4,
    "vw": 0.2,
    "max": 16
  },
  "textLg": {
    "min": 17,
    "base": 16,
    "vw": 0.4,
    "max": 20
  },
  "textXl": {
    "min": 22,
    "base": 17.6,
    "vw": 1.2,
    "max": 32
  },
  "coverLg": {
    "min": 112,
    "base": 0,
    "vw": 30,
    "max": 176
  }
} as const;

/** 종류별 강조색(CSS [data-kind]). */
export const kindTokens = {
  "audio": {
    "accent": "#3ddbc4"
  },
  "video": {
    "accent": "#ff5d73"
  }
} as const;

/** 움직임 줄이기를 켠 사용자에게 덮어쓰는 값(CSS prefers-reduced-motion). */
export const reducedMotionTokens = {
  "durationFast": 0
} as const;

/** 앱에서 그대로 쓸 수 없어 src/theme에서 정하는 값. 원래 CSS 값을 적어 둔다. */
export const appDefinedTokens = {
  "fontBody": "\"Noto Sans KR\", \"Apple SD Gothic Neo\", \"Malgun Gothic\", system-ui, sans-serif",
  "fontDisplay": "\"Bricolage Grotesque\", var(--font-body)",
  "gutter": "max(var(--space-4), env(safe-area-inset-left), env(safe-area-inset-right))",
  "safeTop": "env(safe-area-inset-top, 0px)",
  "safeBottom": "env(safe-area-inset-bottom, 0px)"
} as const;

export type AppDefinedToken = keyof typeof appDefinedTokens;
