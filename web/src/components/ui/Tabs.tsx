import Link from "next/link";
import type { Kind } from "./Chip";
import styles from "./Tabs.module.css";

export type TabItem = { key: string; label: string; href: string; kind: Kind };

/**
 * 링크로 만든 탭. 주소가 바뀌므로 서버가 그릴 수 있고 공유와 뒤로 가기가 그대로 된다.
 * 선택된 탭은 그 종류의 색(청록 또는 코랄)으로 칠한다.
 */
export function Tabs({ items, activeKey, label }: { items: TabItem[]; activeKey: string; label: string }) {
  return (
    <nav className={styles.tabs} aria-label={label}>
      {items.map((item) => (
        <Link
          key={item.key}
          href={item.href}
          className={styles.tab}
          data-kind={item.kind}
          aria-current={item.key === activeKey ? "page" : undefined}
          scroll={false}
          replace
        >
          {item.label}
        </Link>
      ))}
    </nav>
  );
}
