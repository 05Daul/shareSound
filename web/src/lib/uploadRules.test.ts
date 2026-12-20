import { describe, expect, it } from "vitest";
import { AVATAR_RULE, checkFile, checkName } from "./uploadRules";

const MB = 1024 * 1024;

describe("checkName", () => {
  it("앞뒤 공백을 뺀 1~50자만 통과한다", () => {
    expect(checkName("  다울  ")).toBeNull();
    expect(checkName("가".repeat(50))).toBeNull();
    expect(checkName(`  ${"가".repeat(50)}  `)).toBeNull();
    expect(checkName("   ")).toBe("이름을 입력해 주세요.");
    expect(checkName("가".repeat(51))).toBe("이름은 50자를 넘을 수 없습니다.");
  });

  it("백엔드(Java String.length)처럼 UTF-16 단위로 센다: 이모지 25개(50단위)는 통과, 26개는 거절", () => {
    expect(checkName("🎤".repeat(25))).toBeNull();
    expect(checkName("🎤".repeat(26))).not.toBeNull();
  });
});

describe("사진 규칙", () => {
  const file = (name: string, size = 10) => ({ name, size });

  it("jpg, jpeg, png, webp를 5MB까지 받는다", () => {
    for (const name of ["a.jpg", "a.JPEG", "a.png", "a.webp"]) expect(checkFile(AVATAR_RULE, file(name))).toBeNull();
    expect(checkFile(AVATAR_RULE, file("a.png", 5 * MB))).toBeNull();
    expect(checkFile(AVATAR_RULE, file("a.png", 5 * MB + 1))).toBe("사진 파일은 5MB를 넘을 수 없습니다.");
  });

  it("다른 형식은 서버와 같은 문구로, HEIC는 이유와 바꾸는 방법을 알린다", () => {
    expect(checkFile(AVATAR_RULE, file("a.gif"))).toBe("사진 파일은 jpg, png, webp 형식만 올릴 수 있습니다.");
    expect(checkFile(AVATAR_RULE, file("IMG_0001.HEIC"))).toMatch(/^HEIC 사진은 받지 않습니다\. .*JPEG/);
  });
});
