"use client";

import { Button } from "@/components/ui/Button";
import type { Kind } from "@/components/ui/Chip";
import { Notice } from "@/components/ui/Notice";
import { ProgressBar } from "@/components/ui/ProgressBar";
import type { UploadState } from "./useUpload";
import styles from "./UploadForm.module.css";

/** 보내는 중이면 진행률과 취소, 실패하면 서버 문구, 취소했으면 그렇다고 알린다. */
export function UploadStatus({ state, kind, onCancel }: { state: UploadState; kind: Kind; onCancel: () => void }) {
  if (state.phase === "sending") {
    return (
      <div className={styles.sending}>
        <ProgressBar value={state.progress} kind={kind} label="올리는 중" />
        <p className={styles.note}>{state.progress < 1 ? "올리는 중입니다. 화면을 떠나면 멈춥니다." : "서버가 파일을 확인하는 중입니다."}</p>
        <Button variant="quiet" onClick={onCancel}>
          취소
        </Button>
      </div>
    );
  }
  if (state.phase === "failed") return <Notice role="alert">{state.message}</Notice>;
  if (state.phase === "canceled") return <Notice role="status">올리기를 취소했습니다.</Notice>;
  return null;
}
