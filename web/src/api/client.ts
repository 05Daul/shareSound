import createClient from "openapi-fetch";
import { backendUrl } from "@/lib/env";
import type { paths } from "./schema";

// 서버(서버 컴포넌트)는 백엔드를 직접 부르고, 브라우저는 같은 출처의 /api/*를 부른다(next.config.ts의 rewrites).
const baseUrl = typeof window === "undefined" ? backendUrl() : "";

export const api = createClient<paths>({ baseUrl });

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}
