import type { Metadata, Viewport } from "next";
import { cookies } from "next/headers";
import type { ReactNode } from "react";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { SiteHeader } from "@/components/SiteHeader";
import { REFRESH_COOKIE } from "@/lib/authRelay";
import { siteUrl } from "@/lib/site";
import "@/styles/globals.css";

export const metadata: Metadata = {
  // 공유 미리보기의 이미지와 미디어 주소는 절대 주소여야 해서, 상대 주소를 이 주소 기준으로 바꾼다.
  metadataBase: siteUrl,
  title: { default: "shareSound", template: "%s · shareSound" },
  description: "음원과 노래 영상을 올리고 공유하세요.",
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover", // 노치와 홈 바 영역까지 그리고, 여백은 safe-area 변수로 직접 피한다
  themeColor: "#0e1116",
};

export default async function RootLayout({ children }: { children: ReactNode }) {
  // 쿠키는 httpOnly라 값은 브라우저가 못 읽지만, 서버는 유무로 첫 화면의 로그인 상태를 정한다.
  const hasSession = (await cookies()).has(REFRESH_COOKIE);
  return (
    <html lang="ko">
      <body>
        <AuthProvider hasSession={hasSession}>
          <SiteHeader />
          <main>{children}</main>
        </AuthProvider>
      </body>
    </html>
  );
}
