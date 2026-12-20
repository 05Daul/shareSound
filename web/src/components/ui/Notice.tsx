import type { ReactNode } from "react";
import styles from "./Notice.module.css";

/** 비어 있거나 처리 중이거나 실패했을 때 보여 주는 안내. */
export function Notice({ children, role }: { children: ReactNode; role?: "status" | "alert" }) {
  return (
    <p className={styles.notice} role={role}>
      {children}
    </p>
  );
}
