"use client";

import { useEffect, useRef, useState, type CSSProperties } from "react";
import { barsThatFit, resample } from "@/lib/waveform";
import type { Kind } from "./Chip";
import styles from "./Waveform.module.css";

/** 너비를 재기 전(서버가 그릴 때)에 쓰는 막대 수. 좁은 폰에도 들어가는 값이다. */
const DEFAULT_COUNT = 40;

type Props = {
  /** 막대마다 0~100. 비어 있으면(처리 중) 평평한 막대를 그린다. */
  bars: number[];
  kind?: Kind;
  /** 0~1. 이 비율까지 진하게 칠한다(재생 위치). 없으면 모두 같은 농도. */
  progress?: number;
  label: string;
};

/**
 * 음원 파형. 막대 수는 사용 가능한 너비에 맞춰 줄이고(최대값 기준으로 묶음), 막대 굵기와 간격은 토큰을 따른다.
 * 그래서 화면 너비가 달라도 막대가 0px로 찌그러지거나 겹치지 않는다.
 */
export function Waveform({ bars, kind = "audio", progress, label }: Props) {
  const ref = useRef<HTMLDivElement>(null);
  const [count, setCount] = useState(DEFAULT_COUNT);

  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === "undefined") return;
    const measure = () => {
      const style = getComputedStyle(el);
      const bar = parseFloat(style.getPropertyValue("--wave-bar")) || 3;
      const gap = parseFloat(style.getPropertyValue("--wave-gap")) || 2;
      setCount(barsThatFit(el.clientWidth, bar, gap));
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  const flat = bars.length === 0;
  const values = flat ? Array.from({ length: count }, () => 0) : resample(bars, count);
  return (
    <div ref={ref} className={styles.wave} data-kind={kind} data-flat={flat || undefined} role="img" aria-label={label}>
      {values.map((v, i) => (
        <i
          key={i}
          className={styles.bar}
          data-played={progress === undefined ? undefined : i / values.length < progress || undefined}
          data-idle={progress !== undefined || undefined}
          style={{ "--level": Math.min(100, Math.max(0, v)) / 100 } as CSSProperties}
        />
      ))}
    </div>
  );
}
