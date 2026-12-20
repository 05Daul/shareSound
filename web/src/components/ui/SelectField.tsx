import { useId, type SelectHTMLAttributes } from "react";
import styles from "./TextField.module.css";

/** 이름표가 붙은 고르기. 모양은 TextField와 같다. */
export function SelectField({ label, ...rest }: SelectHTMLAttributes<HTMLSelectElement> & { label: string }) {
  const id = useId();
  return (
    <span className={styles.field}>
      <label htmlFor={id} className={styles.label}>
        {label}
      </label>
      <select {...rest} id={id} className={styles.input} />
    </span>
  );
}
