import { useEffect, useRef, type RefObject } from "react";

/** 이만큼 실제로 들어야(봐야) 재생 수, 조회 수를 한 번 올린다. */
export const PLAY_COUNT_SECONDS = 5;

/** timeupdate 한 번 사이에 이보다 크게 위치가 바뀌면 재생이 아니라 건너뛴 것으로 본다(seeking 이벤트를 놓쳤을 때 대비). */
const MAX_STEP_SECONDS = 2;

/**
 * 미디어를 실제로 PLAY_COUNT_SECONDS초 이상 재생하면 report를 한 번만 부른다.
 * 재생 위치가 흐른 만큼만 더하므로 멈춘 시간, 버퍼링, 탐색으로 건너뛴 구간은 들어가지 않는다.
 * 같은 구간을 다시 들으면 다시 더한다(위치가 아니라 들은 시간을 센다).
 */
export function usePlayCount(media: RefObject<HTMLMediaElement | null>, report: () => void): void {
  const latestReport = useRef(report);
  useEffect(() => {
    latestReport.current = report;
  }, [report]);

  useEffect(() => {
    const el = media.current;
    if (!el) return;
    let played = 0;
    let last: number | null = null;
    let reported = false;

    const forget = () => {
      last = null;
    };
    const onTimeUpdate = () => {
      if (reported) return;
      if (el.paused || el.seeking) return forget();
      const now = el.currentTime;
      if (last !== null) {
        const step = now - last;
        if (step > 0 && step <= MAX_STEP_SECONDS) played += step;
      }
      last = now;
      if (played >= PLAY_COUNT_SECONDS) {
        reported = true;
        latestReport.current();
      }
    };

    el.addEventListener("timeupdate", onTimeUpdate);
    el.addEventListener("seeking", forget);
    el.addEventListener("pause", forget);
    return () => {
      el.removeEventListener("timeupdate", onTimeUpdate);
      el.removeEventListener("seeking", forget);
      el.removeEventListener("pause", forget);
    };
  }, [media]);
}
