import Image from "next/image";
import { initialOf } from "@/lib/format";
import styles from "./Avatar.module.css";

/** 둥근 프로필 사진. 사진이 없으면 이름의 첫 글자를 보여 준다. */
export function Avatar({ src, name, size }: { src: string | null; name: string; size: "sm" | "lg" }) {
  return (
    <span className={styles.avatar} data-size={size}>
      {src ? <Image src={src} alt="" fill sizes="5rem" unoptimized className={styles.image} /> : <span aria-hidden="true">{initialOf(name)}</span>}
    </span>
  );
}
