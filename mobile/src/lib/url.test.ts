import { absoluteUrl } from "./url";

const ORIGIN = "http://10.0.0.5:8280";

describe("absoluteUrl", () => {
  it("API의 상대 주소에 백엔드 출처를 붙인다(쿼리 포함)", () => {
    expect(absoluteUrl("/api/tracks/1/cover?v=abc", ORIGIN)).toBe("http://10.0.0.5:8280/api/tracks/1/cover?v=abc");
  });

  it("주소가 없으면 null이다(커버나 사진이 없는 경우)", () => {
    expect(absoluteUrl(null, ORIGIN)).toBeNull();
    expect(absoluteUrl(undefined, ORIGIN)).toBeNull();
    expect(absoluteUrl("", ORIGIN)).toBeNull();
  });

  it("이미 절대 주소면 그대로 둔다(나중의 저장소, CDN 주소)", () => {
    expect(absoluteUrl("https://cdn.example.com/a.jpg", ORIGIN)).toBe("https://cdn.example.com/a.jpg");
  });

  it("다른 호스트로 가는 //주소와 다른 스킴은 버린다", () => {
    expect(absoluteUrl("//evil.example.com/a.jpg", ORIGIN)).toBeNull();
    expect(absoluteUrl("javascript:alert(1)", ORIGIN)).toBeNull();
    expect(absoluteUrl("file:///etc/passwd", ORIGIN)).toBeNull();
    expect(absoluteUrl("api/tracks/1", ORIGIN)).toBeNull();
  });

  it("출처를 주지 않으면 환경변수의 출처(기본 localhost:8080)를 쓴다", () => {
    expect(absoluteUrl("/api/users/1/avatar")).toBe("http://localhost:8080/api/users/1/avatar");
  });
});
