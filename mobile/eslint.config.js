// ESLint 설정. Expo 기본 규칙에 프로젝트 규칙(CLAUDE.md)을 더한다.
const { defineConfig, globalIgnores } = require("eslint/config");
const expoConfig = require("eslint-config-expo/flat");

const sizeProps =
  "margin|marginTop|marginBottom|marginLeft|marginRight|marginHorizontal|marginVertical|" +
  "padding|paddingTop|paddingBottom|paddingLeft|paddingRight|paddingHorizontal|paddingVertical|" +
  "gap|rowGap|columnGap|fontSize|lineHeight|letterSpacing|borderRadius|borderWidth|" +
  "borderTopWidth|borderBottomWidth|borderLeftWidth|borderRightWidth|" +
  "width|height|minWidth|minHeight|maxWidth|maxHeight|top|bottom|left|right|flexBasis";

module.exports = defineConfig([
  expoConfig,
  // 프론트는 TypeScript만 쓰고 any를 쓰지 않는다.
  { files: ["**/*.ts", "**/*.tsx"], rules: { "@typescript-eslint/no-explicit-any": "error" } },
  // 화면과 컴포넌트는 색과 크기를 직접 쓰지 않고 테마(useTheme, useStyles)의 값만 쓴다. 0은 허용한다.
  {
    files: ["src/app/**", "src/components/**"],
    ignores: ["**/*.test.ts", "**/*.test.tsx"], // 테스트는 화면 크기 같은 입력을 숫자로 쓴다.
    rules: {
      "no-restricted-syntax": [
        "error",
        { selector: "Literal[value=/^#[0-9a-fA-F]{3,8}$/]", message: "색은 테마(useTheme)의 값을 쓴다." },
        { selector: "Literal[value=/^(rgb|rgba|hsl|hsla)\\(/]", message: "색은 테마(useTheme)의 값을 쓴다." },
        {
          selector: `Property[key.name=/^(${sizeProps})$/] > Literal[value>0]`,
          message: "크기와 간격은 테마(useTheme)의 값을 쓴다.",
        },
      ],
      "no-restricted-imports": [
        "error",
        { patterns: [{ group: ["**/tokens.generated"], message: "토큰은 @/theme의 useTheme()로 쓴다." }] },
      ],
    },
  },
  globalIgnores(["dist/*", ".expo/*", "src/api/schema.d.ts"]),
]);
