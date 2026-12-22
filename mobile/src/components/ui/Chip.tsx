import { Text, View } from "react-native";
import { lineHeightFor, useStyles, type Kind, type Theme } from "@/theme";

/** 종류 색의 작은 표(길이 등). */
export function Chip({ kind, children }: { kind: Kind; children: string }) {
  const styles = useStyles(makeStyles);
  return (
    <View style={[styles.chip, styles[kind]]}>
      <Text style={styles.label}>{children}</Text>
    </View>
  );
}

const makeStyles = (t: Theme) => ({
  chip: { paddingHorizontal: t.space2, borderRadius: t.radiusSm },
  audio: { backgroundColor: t.kinds.audio.accent },
  video: { backgroundColor: t.kinds.video.accent },
  label: {
    color: t.colorOnAccent,
    fontSize: t.textXs,
    lineHeight: lineHeightFor(t.textXs),
    fontWeight: t.weightBold,
    fontVariant: ["tabular-nums" as const],
  },
});
