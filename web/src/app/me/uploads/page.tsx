import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth/RequireAuth";
import { parseTab } from "@/components/MediaBrowser";
import { Page } from "@/components/Page";
import { MyUploads } from "@/components/upload/MyUploads";
import { Tabs } from "@/components/ui/Tabs";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "내 업로드", robots: { index: false } };

export default async function MyUploadsPage({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const active = parseTab((await searchParams).tab);
  return (
    <Page>
      <h1 className={styles.title}>내 업로드</h1>
      <Tabs
        items={[
          { key: "tracks", label: "트랙", href: "/me/uploads?tab=tracks", kind: "audio" },
          { key: "clips", label: "클립", href: "/me/uploads?tab=clips", kind: "video" },
        ]}
        activeKey={active}
        label="트랙과 클립"
      />
      <RequireAuth>
        <MyUploads key={active} tab={active} />
      </RequireAuth>
    </Page>
  );
}
