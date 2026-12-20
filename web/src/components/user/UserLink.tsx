import Link from "next/link";
import type { UserResponse } from "@/api/types";
import { Avatar } from "@/components/ui/Avatar";
import styles from "./UserLink.module.css";

/** 작은 사진과 이름. 프로필로 가는 링크. */
export function UserLink({ user }: { user: UserResponse }) {
  return (
    <Link href={`/users/${user.id}`} className={styles.link}>
      <Avatar src={user.avatarUrl} name={user.name} size="sm" />
      <span>{user.name}</span>
    </Link>
  );
}
