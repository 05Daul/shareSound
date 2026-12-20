"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { Button } from "@/components/ui/Button";
import { Notice } from "@/components/ui/Notice";
import { TextField } from "@/components/ui/TextField";
import { useAuth } from "./AuthProvider";
import styles from "./LoginPanel.module.css";

export type LoginOptions = {
  /** 서버의 DEV_LOGIN. 꺼져 있으면 개발용 로그인을 그리지 않는다(중계 경로도 404). */
  devLogin: boolean;
  /** 제공자마다 서버에 설정이 있는지. 없으면 버튼을 비활성으로 그린다. */
  google: boolean;
  kakao: boolean;
};

const PROVIDERS = [
  { key: "google", label: "Google로 계속하기" },
  { key: "kakao", label: "카카오로 계속하기" },
] as const;

/** next는 로그인 뒤 돌아갈 같은 출처의 경로다(page가 safeNext로 거른 값). */
export function LoginPanel({ options, next = "/" }: { options: LoginOptions; next?: string }) {
  const { state, session } = useAuth();
  const router = useRouter();
  const [name, setName] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function signInDev(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setPending(true);
    setError(null);
    const failure = await session.signInDev(name);
    setPending(false);
    if (failure) setError(failure);
    else router.replace(next);
  }

  if (state.status === "signedIn") return <Notice role="status">{state.user.name} 님으로 로그인했습니다.</Notice>;

  return (
    <div className={styles.panel}>
      <h1 className={styles.title}>로그인</h1>
      <div className={styles.providers}>
        {PROVIDERS.map((p) => (
          <Button key={p.key} variant="quiet" disabled title={options[p.key] ? "아직 연결하지 않았습니다" : "서버에 설정이 없습니다"}>
            {p.label}
            <span className={styles.hint}>{options[p.key] ? "준비 중" : "설정 없음"}</span>
          </Button>
        ))}
      </div>
      {options.devLogin ? (
        <form className={styles.dev} onSubmit={(e) => void signInDev(e)}>
          <TextField label="개발용 로그인 이름" value={name} onChange={(e) => setName(e.target.value)} required maxLength={50} autoComplete="off" />
          <Button type="submit" disabled={pending || name.trim() === ""}>
            {pending ? "로그인하는 중" : "개발용 로그인"}
          </Button>
        </form>
      ) : null}
      {error ? <Notice role="alert">{error}</Notice> : null}
    </div>
  );
}
