import type { ButtonHTMLAttributes } from "react";
import type { Kind } from "./Chip";
import styles from "./Button.module.css";

type Props = ButtonHTMLAttributes<HTMLButtonElement> & {
  kind?: Kind;
  /** solid는 종류 색으로 채우고, quiet는 테두리만 그린다(로그아웃처럼 덜 중요한 동작). */
  variant?: "solid" | "quiet";
};

export function Button({ kind = "audio", variant = "solid", className, ...rest }: Props) {
  return (
    <button
      {...rest}
      type={rest.type ?? "button"}
      className={[styles.button, className].filter(Boolean).join(" ")}
      data-kind={kind}
      data-variant={variant}
    />
  );
}
