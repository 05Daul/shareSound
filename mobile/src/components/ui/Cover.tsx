import { Image, View } from "react-native";
import { useStyles, type Kind, type Theme } from "@/theme";

/** 정사각 커버. 이미지가 없으면 종류 색의 흐린 면을 보여 준다. src는 절대 주소여야 한다(absoluteUrl). */
export function Cover({ src, kind, size }: { src: string | null; kind: Kind; size: "sm" | "lg" }) {
  const styles = useStyles(makeStyles);
  return (
    <View style={[styles.cover, styles[size]]}>
      {src ? (
        <Image source={{ uri: src }} style={styles.fill} accessibilityIgnoresInvertColors testID="cover-image" />
      ) : (
        // 웹은 강조색에서 표면색으로 가는 그라데이션이다. 앱은 그라데이션 패키지를 아직 넣지 않아 강조색을 표면 위에 흐리게 깐다.
        <View style={[styles.fill, styles.placeholder, styles[kind]]} testID="cover-placeholder" />
      )}
    </View>
  );
}

const makeStyles = (t: Theme) => ({
  cover: { overflow: "hidden" as const, borderRadius: t.radiusMd, backgroundColor: t.colorSurface },
  sm: { width: t.coverSm, height: t.coverSm },
  lg: { width: t.coverLg, height: t.coverLg },
  fill: { width: "100%" as const, height: "100%" as const },
  placeholder: { opacity: 0.5 },
  audio: { backgroundColor: t.kinds.audio.accent },
  video: { backgroundColor: t.kinds.video.accent },
});
