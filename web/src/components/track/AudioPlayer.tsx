"use client";

import { useRef, useState } from "react";
import { api } from "@/api/client";
import { Waveform } from "@/components/ui/Waveform";
import { formatDuration } from "@/lib/format";
import styles from "./AudioPlayer.module.css";

type Props = { trackId: number; src: string; bars: number[]; durationSec: number; title: string };

/** 재생 버튼, 파형(재생 위치까지 진하게), 시간. 파형 위의 슬라이더로 위치를 옮긴다. 처음 재생할 때 재생 수를 올린다. */
export function AudioPlayer({ trackId, src, bars, durationSec, title }: Props) {
  const audio = useRef<HTMLAudioElement>(null);
  const counted = useRef(false);
  const [playing, setPlaying] = useState(false);
  const [time, setTime] = useState(0);
  const [duration, setDuration] = useState(durationSec);

  function toggle() {
    const el = audio.current;
    if (!el) return;
    if (el.paused) void el.play();
    else el.pause();
  }

  function onPlay() {
    setPlaying(true);
    if (counted.current) return;
    counted.current = true;
    void api.POST("/api/tracks/{id}/play", { params: { path: { id: trackId } } }); // 실패해도 재생에는 영향이 없다
  }

  return (
    <div className={styles.player} data-kind="audio">
      <audio
        ref={audio}
        src={src}
        preload="metadata"
        onPlay={onPlay}
        onPause={() => setPlaying(false)}
        onEnded={() => setPlaying(false)}
        onTimeUpdate={(e) => setTime(e.currentTarget.currentTime)}
        onLoadedMetadata={(e) => Number.isFinite(e.currentTarget.duration) && setDuration(e.currentTarget.duration)}
      />
      <button type="button" className={styles.play} onClick={toggle} aria-label={playing ? "일시정지" : "재생"} data-playing={playing || undefined} />
      <div className={styles.track}>
        <Waveform bars={bars} progress={duration > 0 ? time / duration : 0} label={`${title} 파형`} />
        <input
          className={styles.seek}
          type="range"
          min={0}
          max={duration}
          step={0.1}
          value={Math.min(time, duration)}
          aria-label="재생 위치"
          aria-valuetext={`${formatDuration(time)} / ${formatDuration(duration)}`}
          onChange={(e) => {
            if (audio.current) audio.current.currentTime = Number(e.target.value);
          }}
        />
      </div>
      <span className={styles.time}>
        {formatDuration(time)} / {formatDuration(duration)}
      </span>
    </div>
  );
}
