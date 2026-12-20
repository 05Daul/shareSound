/**
 * 업로드 전에 브라우저에서 먼저 보는 규칙. 큰 파일을 다 보낸 뒤에야 거절당하지 않게 하려는 것이고, 최종 검사는 서버가 한다.
 * 백엔드와 중복이다. 값을 바꾸면 함께 바꾼다.
 * - 크기: backend/src/main/resources/application.yml의 sharesound.upload.max-audio, max-cover, max-video
 * - 형식: backend의 track/UploadFormat.java(jpeg는 jpg로 본다)
 * - 제목, 캡션 길이: track/TrackDtos.java의 TrackMeta, clip/ClipDtos.java의 ClipMeta
 * 문구는 서버(track/UploadFiles.java)가 내는 것과 같게 맞춘다.
 */
const MB = 1024 * 1024;

export type FileRule = { label: string; extensions: readonly string[]; maxBytes: number };

export const AUDIO_RULE: FileRule = { label: "음원", extensions: ["mp3", "wav", "m4a"], maxBytes: 100 * MB };
export const COVER_RULE: FileRule = { label: "커버 이미지", extensions: ["jpg", "jpeg", "png", "webp"], maxBytes: 5 * MB };
export const VIDEO_RULE: FileRule = { label: "영상", extensions: ["mp4", "mov", "webm"], maxBytes: 200 * MB };

export const TITLE_MAX = 100;
export const CAPTION_MAX = 300;

/** <input type="file">의 accept 값. */
export function acceptOf(rule: FileRule): string {
  return rule.extensions.map((e) => `.${e}`).join(",");
}

/** 형식과 최대 크기 안내. "mp3, wav, m4a · 최대 100MB" */
export function hintOf(rule: FileRule): string {
  return `${rule.extensions.filter((e) => e !== "jpeg").join(", ")} · 최대 ${rule.maxBytes / MB}MB`;
}

/** 통과하면 null, 아니면 보여 줄 문구. */
export function checkFile(rule: FileRule, file: Pick<File, "name" | "size">): string | null {
  const dot = file.name.lastIndexOf(".");
  const ext = dot < 0 ? "" : file.name.slice(dot + 1).toLowerCase();
  if (!rule.extensions.includes(ext)) {
    return `${rule.label} 파일은 ${rule.extensions.filter((e) => e !== "jpeg").join(", ")} 형식만 올릴 수 있습니다.`;
  }
  if (file.size === 0) return `${rule.label} 파일이 비어 있습니다.`;
  if (file.size > rule.maxBytes) return `${rule.label} 파일은 ${rule.maxBytes / MB}MB를 넘을 수 없습니다.`;
  return null;
}

/** 제목은 앞뒤 공백을 빼고 1자 이상, 100자 이하. 통과하면 null. */
export function checkTitle(title: string): string | null {
  if (title.trim() === "") return "제목을 입력해 주세요.";
  if (title.length > TITLE_MAX) return `제목은 ${TITLE_MAX}자를 넘을 수 없습니다.`;
  return null;
}

export function checkCaption(caption: string): string | null {
  return caption.length > CAPTION_MAX ? `캡션은 ${CAPTION_MAX}자를 넘을 수 없습니다.` : null;
}
