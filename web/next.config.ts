import type { NextConfig } from "next";
import { backendUrl as readBackendUrl } from "./src/lib/env";

// 서버에서만 쓰는 백엔드 주소. API가 /api/tracks/1/audio 같은 상대 주소를 돌려주므로,
// 같은 출처의 /api/*를 백엔드로 넘기면 <audio>, <video>, <img>가 그 주소를 그대로 쓴다(CORS 불필요).
const backendUrl = readBackendUrl();

const config: NextConfig = {
  // 이미지는 백엔드가 이미 줄여서(프로필 256px, 커버 1024px, 썸네일 짧은 변 540px) 내려준다.
  images: { unoptimized: true },
  async rewrites() {
    // /api/auth/*는 넘기지 않는다(404). 로그인은 웹 서버의 /auth/*가 쿠키로 중계하고, 브라우저가 리프레시 토큰을
    // 직접 다루거나 DEV_LOGIN을 끈 서버에서 개발용 로그인(/api/auth/dev)에 닿는 길을 막는다.
    return [{ source: "/api/:path((?!auth(?:/|$)).*)", destination: `${backendUrl}/api/:path` }];
  },
};

export default config;
