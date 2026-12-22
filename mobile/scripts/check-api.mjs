// 커밋된 src/api/schema.d.ts가 ../docs/openapi.json에서 지금 생성한 결과와 같은지 확인한다(웹의 같은 이름 스크립트와 같다).
// 백엔드가 API 모양을 바꿔 docs/openapi.json이 갱신되면, 여기서 실패해 `npm run gen:api`를 하도록 알려 준다.
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const dir = mkdtempSync(join(tmpdir(), "gen-api-"));
const generated = join(dir, "schema.d.ts");
try {
  execFileSync("node_modules/.bin/openapi-typescript", ["../docs/openapi.json", "-o", generated], { stdio: "ignore" });
  const same = readFileSync(generated, "utf8") === readFileSync("src/api/schema.d.ts", "utf8");
  if (!same) {
    console.error("src/api/schema.d.ts가 docs/openapi.json과 다릅니다. `npm run gen:api`로 다시 만들어 함께 커밋하세요.");
    process.exit(1);
  }
  console.log("API 타입이 docs/openapi.json과 같습니다.");
} finally {
  rmSync(dir, { recursive: true, force: true });
}
