"use client";

import { useState, type FormEvent } from "react";
import type { TrackResponse } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { FileField } from "@/components/ui/FileField";
import { SelectField } from "@/components/ui/SelectField";
import { TextField } from "@/components/ui/TextField";
import { acceptOf, CAPTION_MAX, checkCaption, checkFile, hintOf, VIDEO_RULE } from "@/lib/uploadRules";
import { UploadStatus } from "./UploadStatus";
import { jsonPart, useUpload } from "./useUpload";
import styles from "./UploadForm.module.css";

export type SongOption = Pick<TrackResponse, "id" | "title" | "user">;

/**
 * 클립 올리기. 영상, 캡션(선택), 부른 곡(선택). songs는 고를 수 있는 완료된 트랙이고,
 * initialTrackId("이 곡 부르기"로 들어온 곡)가 그 안에 있으면 미리 골라 둔다.
 */
export function ClipUploadForm({ songs, initialTrackId }: { songs: SongOption[]; initialTrackId?: number }) {
  const { state, start, cancel } = useUpload("/api/clips", "/me/uploads?tab=clips");
  const [video, setVideo] = useState<File | null>(null);
  const [caption, setCaption] = useState("");
  const [trackId, setTrackId] = useState(songs.some((s) => s.id === initialTrackId) ? String(initialTrackId) : "");
  const videoError = video ? checkFile(VIDEO_RULE, video) : null;
  const captionError = checkCaption(caption);
  const sending = state.phase === "sending";

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!video || videoError || captionError) return;
    const form = new FormData();
    form.append("meta", jsonPart({ caption: caption.trim() === "" ? null : caption, trackId: trackId === "" ? null : Number(trackId) }));
    form.append("video", video);
    void start(form);
  }

  return (
    <form className={styles.form} onSubmit={submit} data-kind="video" noValidate>
      <fieldset className={styles.fields} disabled={sending}>
        <FileField label="영상" accept={acceptOf(VIDEO_RULE)} hint={`${hintOf(VIDEO_RULE)} · 60초 이하, 소리 포함`} error={videoError} onFile={setVideo} required />
        <TextField label="캡션 (선택)" value={caption} onChange={(e) => setCaption(e.target.value)} maxLength={CAPTION_MAX} autoComplete="off" />
        <SelectField label="부른 곡 (선택)" value={trackId} onChange={(e) => setTrackId(e.target.value)}>
          <option value="">고르지 않음</option>
          {songs.map((s) => (
            <option key={s.id} value={s.id}>
              {s.title} · {s.user.name}
            </option>
          ))}
        </SelectField>
        <Button type="submit" kind="video" className={styles.submit} disabled={!video || Boolean(videoError || captionError)}>
          {sending ? "올리는 중" : "클립 올리기"}
        </Button>
      </fieldset>
      <UploadStatus state={state} kind="video" onCancel={cancel} />
    </form>
  );
}
