import type { ReactNode } from "react";
import { View } from "react-native";
import { useStyles, type Theme } from "@/theme";
import { AppText } from "./AppText";

/** 비어 있음, 실패 같은 안내 상자. */
export function Notice({ message, children }: { message: string; children?: ReactNode }) {
  const styles = useStyles(makeStyles);
  return (
    <View style={styles.notice}>
      <AppText style={styles.text}>{message}</AppText>
      {children}
    </View>
  );
}

const makeStyles = (t: Theme) => ({
  notice: {
    alignItems: "center" as const,
    gap: t.space4,
    paddingVertical: t.space5,
    paddingHorizontal: t.space4,
    borderWidth: t.border.width,
    borderColor: t.border.color,
    borderStyle: t.border.style,
    borderRadius: t.radiusMd,
    backgroundColor: t.colorSurface,
  },
  text: { color: t.colorMuted, textAlign: "center" as const },
});
