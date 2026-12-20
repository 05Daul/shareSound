"use client";

import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { upload, type UploadPath } from "@/api/upload";
import { useAuth } from "@/components/auth/AuthProvider";

export type UploadState =
  | { phase: "idle" }
  | { phase: "sending"; progress: number }
  | { phase: "failed"; message: string }
  | { phase: "canceled" };

/**
 * 폼 하나의 업로드 상태. 끝나면 내 업로드 화면(done)으로 가서 처리 상태를 보여 준다.
 * 화면을 떠나면 보내던 업로드를 멈춘다.
 */
export function useUpload(path: UploadPath, done: string) {
  const { session } = useAuth();
  const router = useRouter();
  const [state, setState] = useState<UploadState>({ phase: "idle" });
  const controller = useRef<AbortController | null>(null);

  useEffect(() => () => controller.current?.abort(), []);

  const start = useCallback(
    async (form: FormData) => {
      const c = new AbortController();
      controller.current = c;
      setState({ phase: "sending", progress: 0 });
      const outcome = await upload({ path, form, session, signal: c.signal, onProgress: (progress) => setState({ phase: "sending", progress }) });
      controller.current = null;
      if (outcome.status === "done") router.push(done);
      else if (outcome.status === "canceled") setState({ phase: "canceled" });
      else setState({ phase: "failed", message: outcome.message });
    },
    [path, done, session, router],
  );

  const cancel = useCallback(() => controller.current?.abort(), []);
  return { state, start, cancel };
}

/** multipart의 meta 부분. 백엔드는 JSON 파트로 받는다(@RequestPart). */
export function jsonPart(value: unknown): Blob {
  return new Blob([JSON.stringify(value)], { type: "application/json" });
}
