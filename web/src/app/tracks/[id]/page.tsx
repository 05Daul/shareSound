import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { getTrack, listClips } from "@/api/queries";
import { ClipGrid, ClipPoster } from "@/components/clip/ClipPoster";
import { Page, Section } from "@/components/Page";
import { AudioPlayer } from "@/components/track/AudioPlayer";
import { ButtonLink } from "@/components/ui/Button";
import { Cover } from "@/components/ui/Cover";
import { Notice } from "@/components/ui/Notice";
import { Waveform } from "@/components/ui/Waveform";
import { UserLink } from "@/components/user/UserLink";
import { formatCount, formatDate, parseId } from "@/lib/format";
import { absoluteUrl } from "@/lib/site";
import styles from "./page.module.css";

type Props = { params: Promise<{ id: string }> };

async function load(params: Props["params"]) {
  const id = parseId((await params).id);
  if (id === null) return null;
  return getTrack(id);
}

/** 공유 링크 미리보기. 처리 중인 트랙도 제목과 커버는 보여 주고, 음원 주소는 완료됐을 때만 넣는다. */
export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const track = await load(params);
  if (!track) return { title: "트랙" };
  const description = `${track.user.name}의 트랙 · 재생 ${formatCount(track.plays)}`;
  return {
    title: track.title,
    description,
    openGraph: {
      type: "music.song",
      title: track.title,
      description,
      images: track.coverUrl ? [track.coverUrl] : undefined,
      audio: track.audioUrl ? [absoluteUrl(track.audioUrl)] : undefined,
    },
    twitter: { card: track.coverUrl ? "summary_large_image" : "summary", title: track.title, description },
  };
}

export default async function TrackPage({ params }: Props) {
  const track = await load(params);
  if (!track) notFound();
  const covers = track.status === "READY" ? await listClips({ trackId: track.id, size: 6 }) : null;

  return (
    <Page>
      <div className={styles.hero}>
        <Cover src={track.coverUrl} alt={`${track.title} 커버`} kind="audio" size="lg" />
        <div className={styles.info}>
          <h1 className={styles.title}>{track.title}</h1>
          <UserLink user={track.user} />
          <p className={styles.stats}>
            재생 {formatCount(track.plays)} · {formatDate(track.createdAt)}
          </p>
        </div>
      </div>

      {track.audioUrl ? (
        <>
          <AudioPlayer trackId={track.id} src={track.audioUrl} bars={track.waveform} durationSec={track.durationSec} title={track.title} />
          {/* 클립은 완료된 곡만 부른 곡으로 고를 수 있다(백엔드 400). 로그인은 올리기 화면이 요구한다. */}
          <ButtonLink href={`/upload?tab=clips&trackId=${track.id}`} kind="video" className={styles.sing}>
            이 곡 부르기
          </ButtonLink>
        </>
      ) : (
        <>
          <Waveform bars={[]} label="처리 중인 트랙의 파형" />
          <Notice role="status">{track.status === "FAILED" ? "처리에 실패한 트랙입니다." : "아직 처리 중입니다. 잠시 후 다시 확인해 주세요."}</Notice>
        </>
      )}

      {covers && covers.items.length > 0 ? (
        <Section title={`이 곡을 부른 영상 · ${covers.totalItems}`}>
          <ClipGrid>
            {covers.items.map((clip) => (
              <ClipPoster key={clip.id} clip={clip} />
            ))}
          </ClipGrid>
          {covers.totalItems > covers.items.length ? <Link href={`/users/${track.user.id}?tab=clips`}>더 보기</Link> : null}
        </Section>
      ) : null}
    </Page>
  );
}
