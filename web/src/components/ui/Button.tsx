import type { ButtonHTMLAttributes } from "react";
import type { Kind } from "./Chip";
import styles from "./Button.module.css";

type Props = ButtonHTMLAttributes<HTMLButtonElement> & { kind?: Kind };

export function Button({ kind = "audio", className, ...rest }: Props) {
  return <button {...rest} type={rest.type ?? "button"} className={[styles.button, className].filter(Boolean).join(" ")} data-kind={kind} />;
}
