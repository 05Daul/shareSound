import Link from "next/link";
import type { TrackResponse } from "@/api/types";
import { Chip } from "@/components/ui/Chip";
import { Cover } from "@/components/ui/Cover";
import { Waveform } from "@/components/ui/Waveform";
import { formatCount, formatDuration } from "@/lib/format";
import styles from "./TrackRow.module.css";

/** 트랙 목록의 한 줄. 커버, 제목, 올린 사람, 파형, 길이. 줄 전체가 상세로 가는 링크다. */
export function TrackRow({ track }: { track: TrackResponse }) {
  return (
    <Link href={`/tracks/${track.id}`} className={styles.row} data-kind="audio">
      <Cover src={track.coverUrl} alt="" kind="audio" size="sm" />
      <span className={styles.meta}>
        <span className={styles.title}>{track.title}</span>
        <span className={styles.sub}>
          {track.user.name} · 재생 {formatCount(track.plays)}
        </span>
        <Waveform bars={track.waveform} label={`${track.title} 파형`} />
      </span>
      <Chip kind="audio">{formatDuration(track.durationSec)}</Chip>
    </Link>
  );
}
