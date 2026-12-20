import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { getClip, getTrack } from "@/api/queries";
import { VideoPlayer } from "@/components/clip/VideoPlayer";
import { Page } from "@/components/Page";
import { Notice } from "@/components/ui/Notice";
import { UserLink } from "@/components/user/UserLink";
import { formatCount, formatDate, parseId } from "@/lib/format";
import { absoluteUrl } from "@/lib/site";
import styles from "./page.module.css";

type Props = { params: Promise<{ id: string }> };

async function load(params: Props["params"]) {
  const id = parseId((await params).id);
  if (id === null) return null;
  return getClip(id);
}

/** 공유 링크 미리보기. 썸네일과 영상 주소는 완료됐을 때만 들어간다. */
export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const clip = await load(params);
  if (!clip) return { title: "클립" };
  const title = clip.caption ?? `${clip.user.name}의 클립`;
  const description = `${clip.user.name}의 클립 · 조회 ${formatCount(clip.views)}`;
  return {
    title,
    description,
    openGraph: {
      type: "video.other",
      title,
      description,
      images: clip.thumbnailUrl ? [clip.thumbnailUrl] : undefined,
      videos: clip.videoUrl ? [{ url: absoluteUrl(clip.videoUrl), type: "video/mp4" }] : undefined,
    },
    twitter: { card: clip.thumbnailUrl ? "summary_large_image" : "summary", title, description },
  };
}

export default async function ClipPage({ params }: Props) {
  const clip = await load(params);
  if (!clip) notFound();
  const song = clip.trackId === null ? null : await getTrack(clip.trackId);

  return (
    <Page>
      {clip.videoUrl ? (
        <VideoPlayer clipId={clip.id} src={clip.videoUrl} poster={clip.thumbnailUrl} />
      ) : (
        <Notice role="status">{clip.status === "FAILED" ? "처리에 실패한 클립입니다." : "아직 처리 중입니다. 잠시 후 다시 확인해 주세요."}</Notice>
      )}
      <div className={styles.info}>
        {clip.caption ? <h1 className={styles.caption}>{clip.caption}</h1> : null}
        <UserLink user={clip.user} />
        <p className={styles.stats}>
          조회 {formatCount(clip.views)} · {formatDate(clip.createdAt)}
        </p>
        {song ? (
          <p className={styles.stats}>
            부른 곡: <Link href={`/tracks/${song.id}`}>{song.title}</Link>
          </p>
        ) : null}
      </div>
    </Page>
  );
}
