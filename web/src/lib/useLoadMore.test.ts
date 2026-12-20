import { act, renderHook } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { Page } from "@/api/types";
import { useLoadMore } from "./useLoadMore";

const page = (n: number, ids: number[], total: number): Page<{ id: number }> => ({
  page: n,
  size: 2,
  totalItems: total,
  items: ids.map((id) => ({ id })),
});

describe("useLoadMore", () => {
  it("다음 쪽을 뒤에 붙이고, 모두 가져오면 더 없다고 알린다", async () => {
    const fetchPage = vi.fn(async (n: number) => page(n, [3, 4], 4));
    const { result } = renderHook(() => useLoadMore(page(0, [1, 2], 4), fetchPage));
    expect(result.current.hasMore).toBe(true);

    await act(() => result.current.loadMore());

    expect(fetchPage).toHaveBeenCalledWith(1);
    expect(result.current.items.map((i) => i.id)).toEqual([1, 2, 3, 4]);
    expect(result.current.hasMore).toBe(false);
  });

  it("처음부터 다 들어 있으면 더 보기가 없다", () => {
    const { result } = renderHook(() => useLoadMore(page(0, [1, 2], 2), vi.fn()));
    expect(result.current.hasMore).toBe(false);
  });

  it("실패하면 목록을 그대로 두고 failed로 알리며, 다시 시도할 수 있다", async () => {
    const fetchPage = vi.fn().mockRejectedValueOnce(new Error("x")).mockResolvedValueOnce(page(1, [3], 3));
    const { result } = renderHook(() => useLoadMore(page(0, [1, 2], 3), fetchPage));

    await act(() => result.current.loadMore());
    expect(result.current.failed).toBe(true);
    expect(result.current.items).toHaveLength(2);

    await act(() => result.current.loadMore());
    expect(result.current.failed).toBe(false);
    expect(result.current.items).toHaveLength(3);
  });
});
