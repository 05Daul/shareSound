import { useState } from "react";
import { View, type LayoutChangeEvent } from "react-native";
import { barsThatFit, resample } from "@/lib/waveform";
import { useStyles, useTheme, type Kind, type Theme } from "@/theme";

/** 너비를 재기 전에 쓰는 막대 수. 좁은 폰에도 들어가는 값이다(웹과 같다). */
const DEFAULT_COUNT = 40;

type Props = {
  /** 막대마다 0~100. 비어 있으면(처리 중) 평평한 막대를 그린다. */
  bars: readonly number[];
  kind?: Kind;
  label: string;
};

/** 음원 파형. 막대 수는 실제 너비에 맞춰 줄이고(최대값 기준으로 묶음), 막대 굵기와 간격은 토큰을 따른다. */
export function Waveform({ bars, kind = "audio", label }: Props) {
  const t = useTheme();
  const styles = useStyles(makeStyles);
  const [count, setCount] = useState(DEFAULT_COUNT);
  const onLayout = (e: LayoutChangeEvent) => setCount(barsThatFit(e.nativeEvent.layout.width, t.waveBar, t.waveGap));

  const flat = bars.length === 0;
  const values = flat ? Array.from({ length: count }, () => 0) : resample(bars, count);
  return (
    <View style={[styles.wave, flat && styles.flat]} onLayout={onLayout} accessible accessibilityRole="image" accessibilityLabel={label}>
      {values.map((v, i) => (
        <View
          key={i}
          style={[
            styles.bar,
            styles[kind],
            { height: t.waveHeight * Math.max(Math.min(100, Math.max(0, v)) / 100, t.waveMin) },
          ]}
        />
      ))}
    </View>
  );
}

const makeStyles = (t: Theme) => ({
  wave: { flexDirection: "row" as const, alignItems: "center" as const, gap: t.waveGap, height: t.waveHeight, minWidth: 0 },
  flat: { opacity: 0.3 },
  bar: { flexGrow: 1, flexShrink: 1, flexBasis: t.waveBar, maxWidth: t.waveBar * 2, borderRadius: t.radiusSm },
  audio: { backgroundColor: t.kinds.audio.accent },
  video: { backgroundColor: t.kinds.video.accent },
});
