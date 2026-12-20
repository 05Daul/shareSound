"use client";

import { useEffect, useState } from "react";

export const POLL_INTERVAL_MS = 3000;

export type Polled<T> = { value: T | null; failed: boolean };

/**
 * load를 한 번 부르고, 결과가 아직 끝나지 않았으면(pending) intervalMs마다 다시 부른다. 끝나면 멈춘다.
 * 탭이 숨겨져 있는 동안에는 부르지 않고, 다시 보이면 바로 이어 간다. 실패해도 같은 간격으로 다시 시도한다.
 * load와 pending은 바뀌지 않는 함수여야 한다(useCallback이나 모듈 함수).
 */
export function usePolling<T>(load: () => Promise<T>, pending: (value: T) => boolean, intervalMs = POLL_INTERVAL_MS): Polled<T> {
  const [state, setState] = useState<Polled<T>>({ value: null, failed: false });

  useEffect(() => {
    let stopped = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let waitingForVisible = false;

    async function tick() {
      timer = undefined;
      let again = true;
      try {
        const value = await load();
        if (stopped) return;
        setState({ value, failed: false });
        again = pending(value);
      } catch {
        if (stopped) return;
        setState((prev) => ({ ...prev, failed: true }));
      }
      if (again) timer = setTimeout(next, intervalMs);
    }

    function next() {
      if (document.visibilityState === "hidden") waitingForVisible = true;
      else void tick();
    }

    function onVisibility() {
      if (document.visibilityState !== "visible" || !waitingForVisible) return;
      waitingForVisible = false;
      void tick();
    }

    document.addEventListener("visibilitychange", onVisibility);
    void tick();
    return () => {
      stopped = true;
      if (timer) clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [load, pending, intervalMs]);

  return state;
}
