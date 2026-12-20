"use client";

import { useCallback } from "react";
import { api } from "@/api/client";
import { PAGE_SIZE } from "@/api/queries";
import type { Page, TrackResponse } from "@/api/types";
import { LoadMoreButton } from "@/components/ui/LoadMoreButton";
import { Notice } from "@/components/ui/Notice";
import { useLoadMore } from "@/lib/useLoadMore";
import { TrackRow } from "./TrackRow";

export function TrackFeed({ initial, userId }: { initial: Page<TrackResponse>; userId?: number }) {
  const fetchPage = useCallback(async (page: number): Promise<Page<TrackResponse>> => {
    const { data } = await api.GET("/api/tracks", { params: { query: { page, size: PAGE_SIZE, userId } } });
    if (!data) throw new Error("목록을 가져오지 못했습니다.");
    return data;
  }, [userId]);
  const list = useLoadMore(initial, fetchPage);

  if (list.items.length === 0) return <Notice>아직 올라온 트랙이 없습니다.</Notice>;
  return (
    <div>
      {list.items.map((t) => (
        <TrackRow key={t.id} track={t} />
      ))}
      <LoadMoreButton list={list} kind="audio" />
    </div>
  );
}
