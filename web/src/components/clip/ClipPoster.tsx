import Image from "next/image";
import Link from "next/link";
import type { ClipResponse } from "@/api/types";
import { Chip } from "@/components/ui/Chip";
import { formatDuration } from "@/lib/format";
import styles from "./ClipPoster.module.css";

/** 세로 9:16 포스터. 가로 영상도 가운데를 기준으로 잘라 채운다. */
export function ClipPoster({ clip }: { clip: ClipResponse }) {
  const caption = clip.caption ?? `${clip.user.name}의 클립`;
  return (
    <Link href={`/clips/${clip.id}`} className={styles.poster} data-kind="video">
      {clip.thumbnailUrl ? <Image src={clip.thumbnailUrl} alt="" fill sizes="(max-width: 600px) 45vw, 12rem" unoptimized className={styles.image} /> : null}
      <span className={styles.chip}>
        <Chip kind="video">{formatDuration(clip.durationSec)}</Chip>
      </span>
      <span className={styles.caption}>{caption}</span>
    </Link>
  );
}

/** 포스터를 화면 너비에 맞춰 칸 수가 늘고 줄게 늘어놓는다. */
export function ClipGrid({ children }: { children: React.ReactNode }) {
  return <div className={styles.grid}>{children}</div>;
}
