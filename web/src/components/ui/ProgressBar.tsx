import type { CSSProperties } from "react";
import type { Kind } from "./Chip";
import styles from "./ProgressBar.module.css";

/** 0~1 진행률 막대. 종류 색으로 칠하고 퍼센트를 함께 보여 준다. */
export function ProgressBar({ value, kind, label }: { value: number; kind: Kind; label: string }) {
  const percent = Math.round(Math.min(1, Math.max(0, value)) * 100);
  return (
    <div className={styles.wrap} data-kind={kind}>
      <div
        className={styles.track}
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        style={{ "--progress": percent / 100 } as CSSProperties}
      >
        <span className={styles.fill} />
      </div>
      <span className={styles.percent} aria-hidden="true">
        {percent}%
      </span>
    </div>
  );
}
