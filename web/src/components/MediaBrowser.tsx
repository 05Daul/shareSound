import { listClips, listTracks } from "@/api/queries";
import { ClipFeed } from "@/components/clip/ClipFeed";
import { TrackFeed } from "@/components/track/TrackFeed";
import { Tabs, type TabItem } from "@/components/ui/Tabs";
import styles from "./MediaBrowser.module.css";

export type BrowserTab = "tracks" | "clips";

export function parseTab(value: string | undefined): BrowserTab {
  return value === "clips" ? "clips" : "tracks";
}

/** 트랙 | 클립 탭과 선택된 탭의 목록. 홈과 프로필이 같이 쓴다. userId가 있으면 그 사용자의 것만. */
export async function MediaBrowser({ basePath, active, userId }: { basePath: string; active: BrowserTab; userId?: number }) {
  const items: TabItem[] = [
    { key: "tracks", label: "트랙", href: `${basePath}?tab=tracks`, kind: "audio" },
    { key: "clips", label: "클립", href: `${basePath}?tab=clips`, kind: "video" },
  ];
  return (
    <section>
      <Tabs items={items} activeKey={active} label="트랙과 클립" />
      <div className={styles.body}>
        {active === "tracks" ? (
          <TrackFeed key={`t-${userId ?? "all"}`} initial={await listTracks({ userId })} userId={userId} />
        ) : (
          <ClipFeed key={`c-${userId ?? "all"}`} initial={await listClips({ userId })} userId={userId} />
        )}
      </div>
    </section>
  );
}
