"use client";

import { useRef } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { usePlayCount } from "@/lib/usePlayCount";
import styles from "./VideoPlayer.module.css";

/** 영상 재생. 5초 이상 보면 조회 수를 올린다. 가로 세로 어느 쪽이든 화면 안에 맞춰 보여 준다. */
export function VideoPlayer({ clipId, src, poster }: { clipId: number; src: string; poster: string | null }) {
  const video = useRef<HTMLVideoElement>(null);
  const { api } = useAuth();
  usePlayCount(video, () => void api.POST("/api/clips/{id}/view", { params: { path: { id: clipId } } }).catch(() => undefined));
  return (
    <video
      ref={video}
      className={styles.video}
      src={src}
      poster={poster ?? undefined}
      controls
      playsInline
      preload="metadata"
    />
  );
}
