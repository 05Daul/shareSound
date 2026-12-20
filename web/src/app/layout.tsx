import type { Metadata, Viewport } from "next";
import type { ReactNode } from "react";
import { SiteHeader } from "@/components/SiteHeader";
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

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="ko">
      <body>
        <SiteHeader />
        <main>{children}</main>
      </body>
    </html>
  );
}
