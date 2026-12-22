"use client";

import { useRouter } from "next/navigation";
import { useEffect, useId, useState, type FormEvent } from "react";
import type { ProfileResponse, UserResponse } from "@/api/types";
import { useAuth } from "@/components/auth/AuthProvider";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { FileField } from "@/components/ui/FileField";
import { TextField } from "@/components/ui/TextField";
import { reloadTo } from "@/lib/navigation";
import { acceptOf, AVATAR_RULE, checkFile, checkName, hintOf } from "@/lib/uploadRules";
import styles from "./ProfileEditor.module.css";

type Result = { ok: true; profile: ProfileResponse | null } | { ok: false; message: string };
type Outcome = { tone: "done" | "failed"; message: string } | null;

const OFFLINE = "서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.";

/**
 * 고른 파일의 미리보기 주소. 파일이 바뀌거나 화면을 떠나면 주소를 풀어 준다.
 * 주소를 만드는 일과 푸는 일을 한 effect에 두어야 개발 모드의 이중 실행(정리 후 재실행)에서도 살아 있는 주소가 남는다.
 */
function usePreview(file: File | null): string | null {
  const [preview, setPreview] = useState<{ file: File; url: string } | null>(null);
  useEffect(() => {
    if (!file) return;
    const url = URL.createObjectURL(file);
    // eslint-disable-next-line react-hooks/set-state-in-effect -- 브라우저 자원(blob 주소)과 맞추는 값이라 effect에서 정한다
    setPreview({ file, url });
    return () => URL.revokeObjectURL(url);
  }, [file]);
  return preview && preview.file === file ? preview.url : null;
}

/** 이름과 프로필 사진 바꾸기, 계정 삭제. RequireAuth 안에 두어 로그인한 사용자에게만 그린다. */
export function ProfileEditor() {
  const { state } = useAuth();
  return state.status === "signedIn" ? <Editor user={state.user} /> : null;
}

function Editor({ user }: { user: UserResponse }) {
  const { session, api } = useAuth();
  const router = useRouter();
  const [name, setName] = useState(user.name);
  const [nameOutcome, setNameOutcome] = useState<Outcome>(null);
  const [photo, setPhoto] = useState<File | null>(null);
  const [photoOutcome, setPhotoOutcome] = useState<Outcome>(null);
  const [fieldKey, setFieldKey] = useState(0);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [busy, setBusy] = useState(false);
  const preview = usePreview(photo);
  const photoError = photo ? checkFile(AVATAR_RULE, photo) : null;

  async function run(request: () => Promise<{ data?: ProfileResponse; error?: { message: string }; response: Response }>): Promise<Result> {
    setBusy(true);
    try {
      const { data, error, response } = await request();
      if (!response.ok) return { ok: false, message: error?.message || `저장하지 못했습니다 (${response.status})` };
      return { ok: true, profile: data ?? null };
    } catch {
      return { ok: false, message: OFFLINE };
    } finally {
      setBusy(false);
    }
  }

  // 헤더는 세션의 사용자로 바로 바뀌고, 서버가 그리는 화면(프로필 페이지)은 refresh로 다시 받는다.
  function apply(next: UserResponse) {
    session.setUser(next);
    router.refresh();
  }

  async function saveName(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const error = checkName(name);
    if (error) return setNameOutcome({ tone: "failed", message: error });
    const result = await run(() => api.PATCH("/api/me", { body: { name: name.trim() } }));
    if (!result.ok) return setNameOutcome({ tone: "failed", message: result.message });
    if (result.profile) {
      setName(result.profile.name);
      apply({ id: result.profile.id, name: result.profile.name, avatarUrl: result.profile.avatarUrl });
    }
    setNameOutcome({ tone: "done", message: "이름을 바꿨습니다." });
  }

  async function savePhoto(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!photo || photoError) return;
    const form = new FormData();
    form.append("avatar", photo);
    // 생성 타입은 multipart의 파일(binary)을 string으로 적는다. openapi-fetch는 FormData를 그대로 보낸다.
    const result = await run(() => api.PUT("/api/me/avatar", { body: form as unknown as { avatar: string } }));
    if (!result.ok) return setPhotoOutcome({ tone: "failed", message: result.message });
    if (result.profile) apply({ id: result.profile.id, name: result.profile.name, avatarUrl: result.profile.avatarUrl });
    setPhoto(null);
    setFieldKey((k) => k + 1);
    setPhotoOutcome({ tone: "done", message: "사진을 바꿨습니다." });
  }

  async function deletePhoto() {
    setConfirmingDelete(false);
    const result = await run(() => api.DELETE("/api/me/avatar"));
    if (!result.ok) return setPhotoOutcome({ tone: "failed", message: result.message });
    apply({ ...user, avatarUrl: null });
    setPhotoOutcome({ tone: "done", message: "사진을 지웠습니다." });
  }

  return (
    <div className={styles.editor}>
      <form className={styles.section} onSubmit={saveName} noValidate data-kind="audio">
        <h2 className={styles.heading}>이름</h2>
        <TextField label="이름" value={name} onChange={(e) => setName(e.target.value)} autoComplete="nickname" disabled={busy} />
        <OutcomeLine outcome={nameOutcome} />
        <Button type="submit" disabled={busy || name.trim() === user.name}>
          이름 저장
        </Button>
      </form>

      <form className={styles.section} onSubmit={savePhoto} noValidate data-kind="audio">
        <h2 className={styles.heading}>프로필 사진</h2>
        <div className={styles.photo}>
          <Avatar src={preview ?? user.avatarUrl} name={user.name} size="lg" />
          <p className={styles.note}>{preview ? "미리보기입니다. 저장하면 바뀝니다." : "정사각형으로 잘라 256px로 줄여 저장합니다."}</p>
        </div>
        <FileField
          key={fieldKey}
          label="새 사진"
          accept={acceptOf(AVATAR_RULE)}
          hint={hintOf(AVATAR_RULE)}
          error={photoError}
          onFile={(f) => {
            setPhoto(f);
            setPhotoOutcome(null);
          }}
          disabled={busy}
        />
        <OutcomeLine outcome={photoOutcome} />
        <div className={styles.actions}>
          <Button type="submit" disabled={busy || !photo || Boolean(photoError)}>
            사진 저장
          </Button>
          {user.avatarUrl && !confirmingDelete ? (
            <Button variant="quiet" onClick={() => setConfirmingDelete(true)} disabled={busy}>
              사진 지우기
            </Button>
          ) : null}
        </div>
        {confirmingDelete ? (
          <div className={styles.confirm} role="group" aria-label="사진 지우기 확인">
            <p className={styles.note}>사진을 지우면 이름의 첫 글자가 보입니다. 지울까요?</p>
            <div className={styles.actions}>
              <Button kind="video" onClick={() => void deletePhoto()} disabled={busy}>
                지우기
              </Button>
              <Button variant="quiet" onClick={() => setConfirmingDelete(false)}>
                취소
              </Button>
            </div>
          </div>
        ) : null}
      </form>

      <AccountDeletion user={user} />
    </div>
  );
}

/**
 * 계정 삭제. 되돌릴 수 없으므로 무엇이 사라지는지 알리고, 이름을 그대로 입력해야 버튼이 켜진다.
 * 지우면 리프레시 쿠키를 지우고 홈을 새로 열어 화면 전체를 로그아웃 상태로 그린다.
 * 서버는 데이터를 바로 없애지 않고 보이지 않게만 한다(소프트 딜리트). 사용자가 되돌릴 방법이 없다는 뜻에서 "되돌릴 수 없다"고 적는다.
 */
function AccountDeletion({ user }: { user: UserResponse }) {
  const { session, api } = useAuth();
  const headingId = useId();
  const [open, setOpen] = useState(false);
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  async function remove() {
    setBusy(true);
    setFailure(null);
    try {
      const { response, error } = await api.DELETE("/api/me");
      if (!response.ok) {
        setFailure(error?.message || `계정을 지우지 못했습니다 (${response.status})`);
        setBusy(false);
        return;
      }
    } catch {
      setFailure(OFFLINE);
      setBusy(false);
      return;
    }
    await session.discard();
    reloadTo("/");
  }

  function close() {
    setOpen(false);
    setTyped("");
    setFailure(null);
  }

  return (
    <section className={styles.section} aria-labelledby={headingId} data-kind="video">
      <h2 id={headingId} className={styles.heading}>
        계정 삭제
      </h2>
      <p className={styles.note}>
        계정을 지우면 프로필과 내가 올린 트랙, 클립이 더 이상 보이지 않고 모든 기기에서 로그아웃됩니다. 다른 사람이 내 곡을 부른 클립은 남지만 부른 곡
        표시는 사라집니다. 되돌릴 수 없습니다. 같은 계정으로 다시 로그인하면 빈 새 계정이 만들어집니다.
      </p>
      {open ? (
        <div className={styles.confirm} role="group" aria-label="계정 삭제 확인">
          <TextField label={`확인을 위해 이름(${user.name})을 입력하세요`} value={typed} onChange={(e) => setTyped(e.target.value)} autoComplete="off" disabled={busy} />
          {failure ? (
            <p role="alert" className={styles.error}>
              {failure}
            </p>
          ) : null}
          <div className={styles.actions}>
            <Button kind="video" onClick={() => void remove()} disabled={busy || typed !== user.name}>
              계정 삭제
            </Button>
            <Button variant="quiet" onClick={close} disabled={busy}>
              취소
            </Button>
          </div>
        </div>
      ) : (
        <div className={styles.actions}>
          <Button variant="quiet" onClick={() => setOpen(true)}>
            계정 삭제…
          </Button>
        </div>
      )}
    </section>
  );
}

function OutcomeLine({ outcome }: { outcome: Outcome }) {
  if (!outcome) return null;
  return (
    <p role={outcome.tone === "failed" ? "alert" : "status"} className={outcome.tone === "failed" ? styles.error : styles.note}>
      {outcome.message}
    </p>
  );
}
