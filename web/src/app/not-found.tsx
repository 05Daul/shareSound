import Link from "next/link";
import { Notice } from "@/components/ui/Notice";
import { Page } from "@/components/Page";

export default function NotFound() {
  return (
    <Page>
      <Notice>찾을 수 없는 페이지입니다.</Notice>
      <Link href="/">홈으로</Link>
    </Page>
  );
}
