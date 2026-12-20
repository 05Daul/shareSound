"use client";

import Link from "next/link";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { useAuth } from "./AuthProvider";
import styles from "./AccountMenu.module.css";

/** 헤더 오른쪽의 로그인 상태. 로그아웃 상태면 "로그인", 로그인 상태면 올리기, 사진, 로그아웃. */
export function AccountMenu() {
  const { state, session } = useAuth();

  if (state.status === "restoring") return <span className={styles.placeholder} aria-hidden="true" />;
  if (state.status === "signedOut") {
    return (
      <Link href="/login" className={styles.login}>
        로그인
      </Link>
    );
  }
  const { user } = state;
  return (
    <span className={styles.menu}>
      <Link href="/upload" className={styles.upload}>
        올리기
      </Link>
      <Link href={`/users/${user.id}`} className={styles.profile} aria-label={`${user.name} 프로필`}>
        <Avatar src={user.avatarUrl} name={user.name} size="sm" />
      </Link>
      <Button variant="quiet" onClick={() => void session.signOut()}>
        로그아웃
      </Button>
    </span>
  );
}
