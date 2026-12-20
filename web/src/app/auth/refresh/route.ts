import type { NextRequest } from "next/server";
import { refreshSession } from "@/lib/authRelay";

export async function POST(request: NextRequest) {
  return refreshSession(request);
}
