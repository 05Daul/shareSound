import { useCallback, useEffect, useRef, useState } from "react";
import { listTracks } from "@/api/tracks";
import type { TrackPage } from "@/api/types";

export type TrackListState =
  | { status: "loading" }
  | { status: "ready"; page: TrackPage; refreshing: boolean }
  | { status: "error" };

/** 트랙 목록 첫 쪽을 가져온다. reload는 다시 시도와 당겨서 새로고침에 쓴다(목록이 있으면 보인 채로 새로 받는다). */
export function useTrackList(): { state: TrackListState; reload: () => void } {
  const [state, setState] = useState<TrackListState>({ status: "loading" });
  // 마지막 요청의 번호. 늦게 도착한 앞 요청의 응답과 화면이 사라진 뒤의 응답은 버린다.
  const latest = useRef(0);

  const fetchPage = useCallback(() => {
    const id = ++latest.current;
    listTracks().then(
      (page) => id === latest.current && setState({ status: "ready", page, refreshing: false }),
      () => id === latest.current && setState({ status: "error" }),
    );
  }, []);

  useEffect(() => {
    fetchPage();
    const current = latest;
    return () => {
      current.current++;
    };
  }, [fetchPage]);

  const reload = useCallback(() => {
    setState((s) => (s.status === "ready" ? { ...s, refreshing: true } : { status: "loading" }));
    fetchPage();
  }, [fetchPage]);

  return { state, reload };
}
