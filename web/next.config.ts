import type { NextConfig } from "next";

// 서버에서만 쓰는 백엔드 주소. API가 /api/tracks/1/audio 같은 상대 주소를 돌려주므로,
// 같은 출처의 /api/*를 백엔드로 넘기면 <audio>, <video>, <img>가 그 주소를 그대로 쓴다(CORS 불필요).
const backendUrl = process.env.BACKEND_URL ?? "http://localhost:8080";

const config: NextConfig = {
  // 이미지는 백엔드가 이미 줄여서(프로필 256px, 커버 1024px, 썸네일 360px) 내려준다.
  images: { unoptimized: true },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default config;
