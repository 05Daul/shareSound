import Link from "next/link";
import { AccountMenu } from "./auth/AccountMenu";
import styles from "./SiteHeader.module.css";

export function SiteHeader() {
  return (
    <header className={styles.header}>
      <div className={styles.inner}>
        <Link href="/" className={styles.logo}>
          share<b>Sound</b>
        </Link>
        <AccountMenu />
      </div>
    </header>
  );
}
