import { Pressable, Text } from "react-native";
import { lineHeightFor, useStyles, type Kind, type Theme } from "@/theme";

/** 둥근 버튼. 높이는 최소 터치 크기(--tap-min, 44) 이상이다. */
export function Button({ label, onPress, kind = "audio" }: { label: string; onPress: () => void; kind?: Kind }) {
  const styles = useStyles(makeStyles);
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [styles.button, styles[kind], pressed && styles.pressed]}
    >
      <Text style={styles.label}>{label}</Text>
    </Pressable>
  );
}

const makeStyles = (t: Theme) => ({
  button: {
    minHeight: t.tapMin,
    minWidth: t.tapMin,
    paddingHorizontal: t.space5,
    borderRadius: t.radiusPill,
    alignItems: "center" as const,
    justifyContent: "center" as const,
  },
  audio: { backgroundColor: t.kinds.audio.accent },
  video: { backgroundColor: t.kinds.video.accent },
  pressed: { opacity: 0.7 },
  label: { color: t.colorOnAccent, fontSize: t.textMd, lineHeight: lineHeightFor(t.textMd), fontWeight: t.weightBold },
});
