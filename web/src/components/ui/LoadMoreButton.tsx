"use client";

import type { LoadMore } from "@/lib/useLoadMore";
import { Button } from "./Button";
import type { Kind } from "./Chip";
import { Notice } from "./Notice";
import styles from "./LoadMoreButton.module.css";

/** "더 보기" 버튼과 실패 안내. 더 가져올 것이 없으면 아무것도 그리지 않는다. */
export function LoadMoreButton<T>({ list, kind }: { list: LoadMore<T>; kind: Kind }) {
  if (!list.hasMore) return null;
  return (
    <div className={styles.wrap}>
      {list.failed ? <Notice role="alert">목록을 가져오지 못했습니다. 다시 시도해 주세요.</Notice> : null}
      <Button kind={kind} onClick={() => void list.loadMore()} disabled={list.loading}>
        {list.loading ? "불러오는 중" : "더 보기"}
      </Button>
    </div>
  );
}
