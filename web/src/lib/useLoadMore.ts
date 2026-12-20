"use client";

import { useCallback, useState } from "react";
import type { Page } from "@/api/types";

export type LoadMore<T> = {
  items: T[];
  hasMore: boolean;
  loading: boolean;
  failed: boolean;
  loadMore: () => Promise<void>;
};

/**
 * "더 보기" 목록의 상태. 첫 쪽은 서버가 그려서 넘기고, 다음 쪽부터 fetchPage로 가져와 뒤에 붙인다.
 * 트랙과 클립 목록이 같이 쓴다.
 */
export function useLoadMore<T>(initial: Page<T>, fetchPage: (page: number) => Promise<Page<T>>): LoadMore<T> {
  const [items, setItems] = useState(initial.items);
  const [page, setPage] = useState(initial.page);
  const [total, setTotal] = useState(initial.totalItems);
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);

  const loadMore = useCallback(async () => {
    if (loading) return;
    setLoading(true);
    setFailed(false);
    try {
      const next = await fetchPage(page + 1);
      setItems((prev) => [...prev, ...next.items]);
      setPage(next.page);
      setTotal(next.totalItems);
    } catch {
      setFailed(true);
    } finally {
      setLoading(false);
    }
  }, [loading, page, fetchPage]);

  return { items, hasMore: items.length < total, loading, failed, loadMore };
}
