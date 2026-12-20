"use client";

import { Button } from "@/components/ui/Button";
import { Notice } from "@/components/ui/Notice";
import { Page } from "@/components/Page";

export default function ErrorPage({ reset }: { error: Error; reset: () => void }) {
  return (
    <Page>
      <Notice role="alert">잠시 문제가 생겼습니다. 다시 시도해 주세요.</Notice>
      <Button onClick={reset}>다시 시도</Button>
    </Page>
  );
}
