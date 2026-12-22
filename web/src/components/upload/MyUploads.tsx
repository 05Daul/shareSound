"use client";

import Link from "next/link";
import { useCallback, useState } from "react";
import type { ClipResponse, MediaStatus, TrackResponse } from "@/api/types";
import { useAuth } from "@/components/auth/AuthProvider";
import type { BrowserTab } from "@/components/MediaBrowser";
import { Button } from "@/components/ui/Button";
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

const OFFLINE = "서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.";

const keyOf = (row: Row) => `${row.kind}:${row.id}`;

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
  // 지운 줄은 다음 목록을 기다리지 않고 바로 뺀다. 서버도 지운 항목을 더는 돌려주지 않는다.
  const [removed, setRemoved] = useState<ReadonlySet<string>>(new Set());
  const [confirming, setConfirming] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [failure, setFailure] = useState<{ key: string; message: string } | null>(null);

  async function remove(row: Row) {
    const key = keyOf(row);
    setBusy(key);
    setFailure(null);
    try {
      const path = { params: { path: { id: row.id } } };
      const { response, error } = row.kind === "audio" ? await api.DELETE("/api/tracks/{id}", path) : await api.DELETE("/api/clips/{id}", path);
      // 404는 이미 지워진 것이다(다른 탭이나 기기에서 지웠다). 바라던 결과와 같으므로 성공으로 본다.
      if (response.ok || response.status === 404) {
        setRemoved((prev) => new Set(prev).add(key));
        setConfirming(null);
      } else {
        setFailure({ key, message: error?.message || `지우지 못했습니다 (${response.status})` });
      }
    } catch {
      setFailure({ key, message: OFFLINE });
    } finally {
      setBusy(null);
    }
  }

  if (!value) return <Notice role={failed ? "alert" : "status"}>{failed ? "목록을 가져오지 못했습니다. 다시 시도하는 중입니다." : "불러오는 중입니다."}</Notice>;
  const rows = value.rows.filter((row) => !removed.has(keyOf(row)));
  const total = value.total - (value.rows.length - rows.length);
  return (
    <div className={styles.wrap}>
      {failed ? <Notice role="alert">목록을 새로 가져오지 못했습니다. 다시 시도하는 중입니다.</Notice> : null}
      {rows.length === 0 ? (
        <Notice>
          아직 올린 {noun}이 없습니다. <Link href={`/upload?tab=${tab}`}>올리러 가기</Link>
        </Notice>
      ) : (
        <ul className={styles.list} aria-live="polite">
          {rows.map((row) => (
            <li key={row.id} className={styles.item}>
              <div className={styles.line}>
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
                {/* 줄 전체가 링크라 버튼은 링크 밖에 둔다(링크 안의 버튼은 누를 때 이동과 겹친다). */}
                {confirming === keyOf(row) ? null : (
                  <Button variant="quiet" className={styles.delete} aria-label={`${row.title} 삭제`} onClick={() => setConfirming(keyOf(row))} disabled={busy !== null}>
                    삭제
                  </Button>
                )}
              </div>
              {confirming === keyOf(row) ? (
                <div className={styles.confirm} role="group" aria-label={`${row.title} 삭제 확인`}>
                  <p className={styles.note}>지우면 목록과 공유 링크에서 사라집니다. 되돌릴 수 없습니다.</p>
                  <div className={styles.actions}>
                    <Button kind="video" onClick={() => void remove(row)} disabled={busy !== null}>
                      지우기
                    </Button>
                    <Button variant="quiet" onClick={() => setConfirming(null)} disabled={busy !== null}>
                      취소
                    </Button>
                  </div>
                </div>
              ) : null}
              {failure?.key === keyOf(row) ? (
                <p role="alert" className={styles.error}>
                  {failure.message}
                </p>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      {total > rows.length ? <p className={styles.more}>최근 {rows.length}개만 보여 줍니다.</p> : null}
    </div>
  );
}
