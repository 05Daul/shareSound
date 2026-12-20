import { defineConfig, globalIgnores } from "eslint/config";
import nextVitals from "eslint-config-next/core-web-vitals";
import nextTs from "eslint-config-next/typescript";

export default defineConfig([
  ...nextVitals,
  ...nextTs,
  // 프론트는 TypeScript만 쓰고 any를 쓰지 않는다(CLAUDE.md).
  { rules: { "@typescript-eslint/no-explicit-any": "error" } },
  globalIgnores([".next/**", "node_modules/**", "src/api/schema.d.ts", "next-env.d.ts"]),
]);
