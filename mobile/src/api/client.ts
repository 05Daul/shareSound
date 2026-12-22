import createClient from "openapi-fetch";
import { apiOrigin } from "@/lib/env";
import type { paths } from "./schema";

// 앱은 같은 출처가 없으므로 백엔드 출처(EXPO_PUBLIC_API_ORIGIN)를 직접 부른다. CORS는 브라우저 규칙이라 앱에는 해당하지 않는다.
// fetch는 부를 때마다 전역에서 읽는다(테스트가 전역 fetch를 바꿀 수 있게).
export const api = createClient<paths>({ baseUrl: apiOrigin(), fetch: (request) => globalThis.fetch(request) });

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}
