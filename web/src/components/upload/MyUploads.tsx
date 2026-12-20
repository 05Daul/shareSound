"use client";

import Link from "next/link";
import { useCallback } from "react";
import type { ClipResponse, MediaStatus, TrackResponse } from "@/api/types";
import { useAuth } from "@/components/auth/AuthProvider";
import type { BrowserTab } from "@/components/MediaBrowser";
import type { Kind } from "@/components/ui/Chip";
import { Cover } from "@/components/ui/Cover";
import { Notice } from "@/components/ui/Notice";
import { formatDate, formatDuration } from "@/lib/format";
import { usePolling } from "@/lib/usePolling";
import styles from "./MyUploads.module.css";

/** 한 번에 보여 주는 수(백엔드 최대). 처리 상태를 보려는 화면이라 최근 것만 보여 준다. */
const SIZE = 50;

/** 트랙과 클립을 같은 줄 모양으로 보여 주기 위한 모양. */
type Row = { id: number; kind: Kind; href: string; title: string; image: string | null; durationSec: number; createdAt: string; status: MediaStatus; failureReason: string | null };
type Rows = { rows: Row[]; total: number };

const STATUS_LABEL: Record<MediaStatus, string> = { PROCESSING: "처리 중", READY: "완료", FAILED: "실패" };

function trackRow(t: TrackResponse): Row {
  return { id: t.id, kind: "audio", href: `/tracks/${t.id}`, title: t.title, image: t.coverUrl, durationSec: t.durationSec, createdAt: t.createdAt, status: t.status, failureReason: t.failureReason };
}

function clipRow(c: ClipResponse): Row {
  return { id: c.id, kind: "video", href: `/clips/${c.id}`, title: c.caption ?? "캡션 없는 클립", image: c.thumbnailUrl, durationSec: c.durationSec, createdAt: c.createdAt, status: c.status, failureReason: c.failureReason };
}

const hasProcessing = ({ rows }: Rows) => rows.some((r) => r.status === "PROCESSING");

/** 내 트랙 또는 내 클립(처리 중과 실패 포함). 처리 중인 항목이 있으면 끝날 때까지 몇 초마다 다시 가져온다. */
export function MyUploads({ tab }: { tab: BrowserTab }) {
  const { api } = useAuth();
  const load = useCallback(async (): Promise<Rows> => {
    const query = { params: { query: { size: SIZE } } };
    if (tab === "tracks") {
      const { data } = await api.GET("/api/me/tracks", query);
      if (!data) throw new Error("목록을 가져오지 못했습니다.");
      return { rows: data.items.map(trackRow), total: data.totalItems };
    }
    const { data } = await api.GET("/api/me/clips", query);
    if (!data) throw new Error("목록을 가져오지 못했습니다.");
    return { rows: data.items.map(clipRow), total: data.totalItems };
  }, [api, tab]);
  const { value, failed } = usePolling(load, hasProcessing);
  const kind: Kind = tab === "tracks" ? "audio" : "video";
  const noun = tab === "tracks" ? "트랙" : "클립";

  if (!value) return <Notice role={failed ? "alert" : "status"}>{failed ? "목록을 가져오지 못했습니다. 다시 시도하는 중입니다." : "불러오는 중입니다."}</Notice>;
  return (
    <div className={styles.wrap}>
      {failed ? <Notice role="alert">목록을 새로 가져오지 못했습니다. 다시 시도하는 중입니다.</Notice> : null}
      {value.rows.length === 0 ? (
        <Notice>
          아직 올린 {noun}이 없습니다. <Link href={`/upload?tab=${tab}`}>올리러 가기</Link>
        </Notice>
      ) : (
        <ul className={styles.list} aria-live="polite">
          {value.rows.map((row) => (
            <li key={row.id}>
              <Link href={row.href} className={styles.row} data-kind={kind}>
                <Cover src={row.image} alt="" kind={kind} size="sm" />
                <span className={styles.meta}>
                  <span className={styles.title}>{row.title}</span>
                  <span className={styles.sub}>
                    {formatDate(row.createdAt)}
                    {row.status === "READY" ? ` · ${formatDuration(row.durationSec)}` : ""}
                  </span>
                  {row.status === "FAILED" && row.failureReason ? <span className={styles.reason}>{row.failureReason}</span> : null}
                </span>
                <span className={styles.status} data-status={row.status}>
                  {STATUS_LABEL[row.status]}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      {value.total > value.rows.length ? <p className={styles.more}>최근 {value.rows.length}개만 보여 줍니다.</p> : null}
    </div>
  );
}
