import { useId, type InputHTMLAttributes } from "react";
import styles from "./TextField.module.css";

/** 이름표가 붙은 한 줄 입력. */
export function TextField({ label, ...rest }: InputHTMLAttributes<HTMLInputElement> & { label: string }) {
  const id = useId();
  return (
    <span className={styles.field}>
      <label htmlFor={id} className={styles.label}>
        {label}
      </label>
      <input {...rest} id={id} className={styles.input} />
    </span>
  );
}
