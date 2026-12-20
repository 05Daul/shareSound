"use client";

import { useRef, useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { Waveform } from "@/components/ui/Waveform";
import { formatDuration } from "@/lib/format";
import { usePlayCount } from "@/lib/usePlayCount";
import styles from "./AudioPlayer.module.css";

type Props = { trackId: number; src: string; bars: number[]; durationSec: number; title: string };

/** 재생 버튼, 파형(재생 위치까지 진하게), 시간. 파형 위의 슬라이더로 위치를 옮긴다. 5초 이상 들으면 재생 수를 올린다. */
export function AudioPlayer({ trackId, src, bars, durationSec, title }: Props) {
  const audio = useRef<HTMLAudioElement>(null);
  const { api } = useAuth();
  const [playing, setPlaying] = useState(false);
  const [time, setTime] = useState(0);
  const [duration, setDuration] = useState(durationSec);

  function toggle() {
    const el = audio.current;
    if (!el) return;
    if (el.paused) void el.play();
    else el.pause();
  }

  // 로그인했으면 토큰을 붙여 사용자 기준으로, 아니면 익명 쿠키 기준으로 센다. 실패해도 재생에는 영향이 없다.
  usePlayCount(audio, () => void api.POST("/api/tracks/{id}/play", { params: { path: { id: trackId } } }).catch(() => undefined));

  return (
    <div className={styles.player} data-kind="audio">
      <audio
        ref={audio}
        src={src}
        preload="metadata"
        onPlay={() => setPlaying(true)}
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
