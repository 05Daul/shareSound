"use client";

import { useState, type FormEvent } from "react";
import { Button } from "@/components/ui/Button";
import { FileField } from "@/components/ui/FileField";
import { TextField } from "@/components/ui/TextField";
import { acceptOf, AUDIO_RULE, checkFile, checkTitle, COVER_RULE, hintOf, TITLE_MAX } from "@/lib/uploadRules";
import { UploadStatus } from "./UploadStatus";
import { jsonPart, useUpload } from "./useUpload";
import styles from "./UploadForm.module.css";

/** 트랙 올리기. 제목, 음원, 커버(선택). 크기와 형식은 보내기 전에 먼저 확인하고, 최종 검사는 서버가 한다. */
export function TrackUploadForm() {
  const { state, start, cancel } = useUpload("/api/tracks", "/me/uploads?tab=tracks");
  const [title, setTitle] = useState("");
  const [audio, setAudio] = useState<File | null>(null);
  const [cover, setCover] = useState<File | null>(null);
  const [titleError, setTitleError] = useState<string | null>(null);
  const audioError = audio ? checkFile(AUDIO_RULE, audio) : null;
  const coverError = cover ? checkFile(COVER_RULE, cover) : null;
  const sending = state.phase === "sending";

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const error = checkTitle(title);
    setTitleError(error);
    if (error || !audio || audioError || coverError) return;
    const form = new FormData();
    form.append("meta", jsonPart({ title }));
    form.append("audio", audio);
    if (cover) form.append("cover", cover);
    void start(form);
  }

  return (
    <form className={styles.form} onSubmit={submit} data-kind="audio" noValidate>
      <fieldset className={styles.fields} disabled={sending}>
        <TextField label="제목" value={title} onChange={(e) => setTitle(e.target.value)} maxLength={TITLE_MAX} required autoComplete="off" />
        {titleError ? (
          <p role="alert" className={styles.note}>
            {titleError}
          </p>
        ) : null}
        <FileField label="음원" accept={acceptOf(AUDIO_RULE)} hint={hintOf(AUDIO_RULE)} error={audioError} onFile={setAudio} required />
        <FileField label="커버 이미지 (선택)" accept={acceptOf(COVER_RULE)} hint={hintOf(COVER_RULE)} error={coverError} onFile={setCover} />
        <Button type="submit" kind="audio" className={styles.submit} disabled={!audio || Boolean(audioError || coverError)}>
          {sending ? "올리는 중" : "트랙 올리기"}
        </Button>
      </fieldset>
      <UploadStatus state={state} kind="audio" onCancel={cancel} />
    </form>
  );
}
