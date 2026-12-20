import type { ReactNode } from "react";
import styles from "./Chip.module.css";

export type Kind = "audio" | "video";

/** 종류 색(청록 또는 코랄)을 입힌 작은 표시. 길이나 상태를 보여 준다. */
export function Chip({ kind, children }: { kind: Kind; children: ReactNode }) {
  return (
    <span className={styles.chip} data-kind={kind}>
      {children}
    </span>
  );
}
