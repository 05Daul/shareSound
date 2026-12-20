"use client";

import Link from "next/link";
import { useAuth } from "@/components/auth/AuthProvider";
import styles from "./OwnProfileLink.module.css";

/** 보고 있는 프로필이 로그인한 본인일 때만 "프로필 수정"을 보인다. 서버가 그리는 프로필 페이지에 넣는다. */
export function OwnProfileLink({ userId }: { userId: number }) {
  const { state } = useAuth();
  if (state.status !== "signedIn" || state.user.id !== userId) return null;
  return (
    <Link href="/me/profile" className={styles.link}>
      프로필 수정
    </Link>
  );
}
