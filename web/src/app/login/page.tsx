import type { Metadata } from "next";
import { connection } from "next/server";
import { LoginPanel } from "@/components/auth/LoginPanel";
import { Page } from "@/components/Page";
import { devLoginEnabled } from "@/lib/authRelay";
import { safeNext } from "@/lib/site";

export const metadata: Metadata = { title: "로그인", robots: { index: false } };

export default async function LoginPage({ searchParams }: { searchParams: Promise<{ next?: string | string[] }> }) {
  const { next } = await searchParams;
  // 환경변수를 빌드 때가 아니라 요청 때 읽는다. 같은 빌드를 DEV_LOGIN만 바꿔 띄울 수 있다.
  await connection();
  return (
    <Page>
      <LoginPanel
        next={safeNext(typeof next === "string" ? next : null)}
        options={{
          devLogin: devLoginEnabled(),
          google: Boolean(process.env.GOOGLE_CLIENT_ID),
          kakao: Boolean(process.env.KAKAO_JS_KEY),
        }}
      />
    </Page>
  );
}
