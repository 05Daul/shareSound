import type { Metadata } from "next";
import Link from "next/link";
import { getTrack, listTracks } from "@/api/queries";
import { RequireAuth } from "@/components/auth/RequireAuth";
import { parseTab } from "@/components/MediaBrowser";
import { Page } from "@/components/Page";
import { ClipUploadForm, type SongOption } from "@/components/upload/ClipUploadForm";
import { TrackUploadForm } from "@/components/upload/TrackUploadForm";
import { Notice } from "@/components/ui/Notice";
import { Tabs } from "@/components/ui/Tabs";
import { parseId } from "@/lib/format";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "올리기", robots: { index: false } };

/** 부른 곡으로 고를 수 있는 곡의 수. 검색이 없어(MVP 제외) 최근 완료된 트랙에서 고른다. */
const SONG_CHOICES = 50;

type Props = { searchParams: Promise<{ tab?: string; trackId?: string }> };

/** 부른 곡 후보와 "이 곡 부르기"로 들어온 곡. 그 곡이 아직 완료되지 않았으면 고를 수 없다(백엔드 400). */
async function songChoices(trackId: number | null): Promise<{ songs: SongOption[]; unavailable: boolean }> {
  const recent = (await listTracks({ size: SONG_CHOICES })).items;
  const picked = trackId === null || recent.some((t) => t.id === trackId) ? null : await getTrack(trackId);
  const songs = picked?.status === "READY" ? [picked, ...recent] : recent;
  return {
    songs: songs.map(({ id, title, user }) => ({ id, title, user })),
    unavailable: trackId !== null && !songs.some((t) => t.id === trackId),
  };
}

export default async function UploadPage({ searchParams }: Props) {
  const { tab, trackId: rawTrackId } = await searchParams;
  const active = parseTab(tab);
  const trackId = rawTrackId ? parseId(rawTrackId) : null;
  const clipsHref = trackId ? `/upload?tab=clips&trackId=${trackId}` : "/upload?tab=clips";
  const choices = active === "clips" ? await songChoices(trackId) : null;

  return (
    <Page>
      <div className={styles.head}>
        <h1 className={styles.title}>올리기</h1>
        <Link href={`/me/uploads?tab=${active}`} className={styles.mine}>
          내 업로드
        </Link>
      </div>
      <Tabs
        items={[
          { key: "tracks", label: "트랙", href: "/upload?tab=tracks", kind: "audio" },
          { key: "clips", label: "클립", href: clipsHref, kind: "video" },
        ]}
        activeKey={active}
        label="올릴 종류"
      />
      <RequireAuth>
        {choices ? (
          <>
            {choices.unavailable ? <Notice role="status">처리가 끝난 곡만 부른 곡으로 고를 수 있습니다.</Notice> : null}
            <ClipUploadForm songs={choices.songs} initialTrackId={trackId ?? undefined} />
          </>
        ) : (
          <TrackUploadForm />
        )}
      </RequireAuth>
    </Page>
  );
}
