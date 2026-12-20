import { useId, type InputHTMLAttributes } from "react";
import styles from "./FileField.module.css";

type Props = Omit<InputHTMLAttributes<HTMLInputElement>, "type" | "onChange"> & {
  label: string;
  /** 형식과 최대 크기 같은 안내. */
  hint: string;
  /** 고른 파일에 문제가 있으면 그 문구. */
  error?: string | null;
  onFile: (file: File | null) => void;
};

/** 이름표와 안내가 붙은 파일 선택. 문제가 있으면 입력 아래에 문구를 보이고 입력을 invalid로 표시한다. */
export function FileField({ label, hint, error, onFile, ...rest }: Props) {
  const id = useId();
  return (
    <span className={styles.field}>
      <label htmlFor={id} className={styles.label}>
        {label}
      </label>
      <input
        {...rest}
        id={id}
        type="file"
        className={styles.input}
        aria-invalid={error ? true : undefined}
        aria-describedby={`${id}-hint`}
        onChange={(e) => onFile(e.target.files?.[0] ?? null)}
      />
      <span id={`${id}-hint`} className={styles.hint}>
        {error ? (
          <span role="alert" className={styles.error}>
            {error}
          </span>
        ) : (
          hint
        )}
      </span>
    </span>
  );
}
