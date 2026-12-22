import { View } from "react-native";
import type { TrackResponse } from "@/api/types";
import { AppText } from "@/components/ui/AppText";
import { Chip } from "@/components/ui/Chip";
import { Cover } from "@/components/ui/Cover";
import { Waveform } from "@/components/ui/Waveform";
import { formatCount, formatDuration } from "@/lib/format";
import { absoluteUrl } from "@/lib/url";
import { useStyles, type Theme } from "@/theme";

/** 트랙 목록의 한 줄. 커버, 제목, 올린 사람, 파형, 길이(웹 TrackRow와 같은 배치). 상세 화면은 다음 단계라 아직 누를 수 없다. */
export function TrackRow({ track }: { track: TrackResponse }) {
  const styles = useStyles(makeStyles);
  return (
    <View style={styles.row} testID={`track-${track.id}`}>
      <Cover src={absoluteUrl(track.coverUrl)} kind="audio" size="sm" />
      <View style={styles.meta}>
        <AppText variant="title" numberOfLines={1}>
          {track.title}
        </AppText>
        <AppText variant="sub" numberOfLines={1}>
          {`${track.user.name} · 재생 ${formatCount(track.plays)}`}
        </AppText>
        <Waveform bars={track.waveform} label={`${track.title} 파형`} />
      </View>
      <Chip kind="audio">{formatDuration(track.durationSec)}</Chip>
    </View>
  );
}

const makeStyles = (t: Theme) => ({
  row: {
    flexDirection: "row" as const,
    alignItems: "center" as const,
    gap: t.space3,
    minHeight: t.tapMin,
    paddingVertical: t.space3,
    borderBottomWidth: t.border.width,
    borderBottomColor: t.border.color,
  },
  meta: { flex: 1, minWidth: 0, gap: t.space1 },
});
