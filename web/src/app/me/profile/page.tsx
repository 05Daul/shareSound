import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth/RequireAuth";
import { Page } from "@/components/Page";
import { ProfileEditor } from "@/components/user/ProfileEditor";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "프로필 수정", robots: { index: false } };

export default function ProfileEditPage() {
  return (
    <Page>
      <h1 className={styles.title}>프로필 수정</h1>
      <RequireAuth>
        <ProfileEditor />
      </RequireAuth>
    </Page>
  );
}
