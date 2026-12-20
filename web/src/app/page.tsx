import { MediaBrowser, parseTab } from "@/components/MediaBrowser";
import { Page } from "@/components/Page";

export default async function Home({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const { tab } = await searchParams;
  return (
    <Page>
      <MediaBrowser basePath="/" active={parseTab(tab)} />
    </Page>
  );
}
