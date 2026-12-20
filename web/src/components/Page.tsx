import type { ReactNode } from "react";
import styles from "./Page.module.css";

/** 페이지의 본문 폭과 가장자리 여백. 모든 페이지가 같이 쓴다. */
export function Page({ children }: { children: ReactNode }) {
  return <div className={styles.page}>{children}</div>;
}

export function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className={styles.section}>
      <h2 className={styles.heading}>{title}</h2>
      {children}
    </section>
  );
}
