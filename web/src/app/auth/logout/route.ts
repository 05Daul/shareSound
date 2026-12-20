import type { NextRequest } from "next/server";
import { endSession } from "@/lib/authRelay";

export async function POST(request: NextRequest) {
  return endSession(request);
}
