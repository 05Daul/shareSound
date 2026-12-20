"use client";

import { useRef } from "react";
import { api } from "@/api/client";
import styles from "./VideoPlayer.module.css";

/** 영상 재생. 처음 재생할 때 조회 수를 올린다. 가로 세로 어느 쪽이든 화면 안에 맞춰 보여 준다. */
export function VideoPlayer({ clipId, src, poster }: { clipId: number; src: string; poster: string | null }) {
  const counted = useRef(false);
  return (
    <video
      className={styles.video}
      src={src}
      poster={poster ?? undefined}
      controls
      playsInline
      preload="metadata"
      onPlay={() => {
        if (counted.current) return;
        counted.current = true;
        void api.POST("/api/clips/{id}/view", { params: { path: { id: clipId } } });
      }}
    />
  );
}
