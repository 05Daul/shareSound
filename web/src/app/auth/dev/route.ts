import type { NextRequest } from "next/server";
import { issueSession, notFound } from "@/lib/authRelay";
import { devLoginEnabled } from "@/lib/env";

/** 개발용 로그인. DEV_LOGIN=true일 때만 열리고, 아니면 경로가 없는 것처럼 404다. */
export async function POST(request: NextRequest) {
  if (!devLoginEnabled()) return notFound();
  const body: unknown = await request.json().catch(() => null);
  const name = typeof body === "object" && body !== null && "name" in body && typeof body.name === "string" ? body.name.trim() : "";
  return issueSession("/api/auth/dev", { name });
}
