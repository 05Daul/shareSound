import Image from "next/image";
import type { Kind } from "./Chip";
import styles from "./Cover.module.css";

/** 정사각 커버나 사진. 이미지가 없으면 종류 색의 그림자 면을 보여 준다. */
export function Cover({ src, alt, kind, size }: { src: string | null; alt: string; kind: Kind; size: "sm" | "lg" }) {
  return (
    <span className={styles.cover} data-kind={kind} data-size={size}>
      {src ? <Image src={src} alt={alt} fill sizes="(max-width: 600px) 30vw, 11rem" unoptimized className={styles.image} /> : null}
    </span>
  );
}
