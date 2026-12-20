import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getProfile } from "@/api/queries";
import { MediaBrowser, parseTab } from "@/components/MediaBrowser";
import { Page } from "@/components/Page";
import { Avatar } from "@/components/ui/Avatar";
import { OwnProfileLink } from "@/components/user/OwnProfileLink";
import { formatCount, parseId } from "@/lib/format";
import styles from "./page.module.css";

type Props = { params: Promise<{ id: string }>; searchParams: Promise<{ tab?: string }> };

async function load(params: Props["params"]) {
  const id = parseId((await params).id);
  if (id === null) return null;
  return getProfile(id);
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const profile = await load(params);
  if (!profile) return { title: "프로필" };
  const description = `트랙 ${profile.trackCount} · 클립 ${profile.clipCount}`;
  return {
    title: profile.name,
    description,
    openGraph: { type: "profile", title: profile.name, description, images: profile.avatarUrl ? [profile.avatarUrl] : undefined },
  };
}

export default async function UserPage({ params, searchParams }: Props) {
  const profile = await load(params);
  if (!profile) notFound();
  const { tab } = await searchParams;

  return (
    <Page>
      <div className={styles.head}>
        <Avatar src={profile.avatarUrl} name={profile.name} size="lg" />
        <div>
          <h1 className={styles.name}>{profile.name}</h1>
          <p className={styles.stats}>
            트랙 {formatCount(profile.trackCount)} · 클립 {formatCount(profile.clipCount)}
          </p>
          <OwnProfileLink userId={profile.id} />
        </div>
      </div>
      <MediaBrowser basePath={`/users/${profile.id}`} active={parseTab(tab)} userId={profile.id} />
    </Page>
  );
}
