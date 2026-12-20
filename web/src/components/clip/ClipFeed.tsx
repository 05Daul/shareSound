"use client";

import { useCallback } from "react";
import { api } from "@/api/client";
import { PAGE_SIZE } from "@/api/queries";
import type { ClipResponse, Page } from "@/api/types";
import { LoadMoreButton } from "@/components/ui/LoadMoreButton";
import { Notice } from "@/components/ui/Notice";
import { useLoadMore } from "@/lib/useLoadMore";
import { ClipGrid, ClipPoster } from "./ClipPoster";

export function ClipFeed({ initial, userId }: { initial: Page<ClipResponse>; userId?: number }) {
  const fetchPage = useCallback(async (page: number): Promise<Page<ClipResponse>> => {
    const { data } = await api.GET("/api/clips", { params: { query: { page, size: PAGE_SIZE, userId } } });
    if (!data) throw new Error("목록을 가져오지 못했습니다.");
    return data;
  }, [userId]);
  const list = useLoadMore(initial, fetchPage);

  if (list.items.length === 0) return <Notice>아직 올라온 클립이 없습니다.</Notice>;
  return (
    <div>
      <ClipGrid>
        {list.items.map((c) => (
          <ClipPoster key={c.id} clip={c} />
        ))}
      </ClipGrid>
      <LoadMoreButton list={list} kind="video" />
    </div>
  );
}
