import Link from "next/link";
import type { ButtonHTMLAttributes, ComponentProps } from "react";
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

/** 버튼 모양의 링크. 다른 화면으로 가는 주요 동작("이 곡 부르기")에 쓴다. */
export function ButtonLink({ kind = "audio", variant = "solid", className, ...rest }: ComponentProps<typeof Link> & { kind?: Kind; variant?: "solid" | "quiet" }) {
  return <Link {...rest} className={[styles.button, styles.link, className].filter(Boolean).join(" ")} data-kind={kind} data-variant={variant} />;
}
