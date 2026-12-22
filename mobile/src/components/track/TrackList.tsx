import { ActivityIndicator, FlatList, RefreshControl, View } from "react-native";
import { AppText } from "@/components/ui/AppText";
import { Button } from "@/components/ui/Button";
import { Notice } from "@/components/ui/Notice";
import { useStyles, useTheme, type Theme } from "@/theme";
import { TrackRow } from "./TrackRow";
import { useTrackList } from "./useTrackList";

/** 트랙 탭. 공개 트랙(완료된 것) 첫 쪽을 보여 준다. 더 보기, 상세, 재생은 다음 단계다. */
export function TrackList() {
  const t = useTheme();
  const styles = useStyles(makeStyles);
  const { state, reload } = useTrackList();

  const header = (
    <View style={styles.header}>
      <AppText variant="heading" accessibilityRole="header">
        트랙
      </AppText>
    </View>
  );

  if (state.status === "loading") {
    return (
      <View style={styles.screen}>
        <View style={styles.column}>
          {header}
          <ActivityIndicator color={t.kinds.audio.accent} accessibilityLabel="불러오는 중" />
        </View>
      </View>
    );
  }

  if (state.status === "error") {
    return (
      <View style={styles.screen}>
        <View style={styles.column}>
          {header}
          <Notice message="트랙 목록을 가져오지 못했습니다. 연결을 확인하고 다시 시도해 주세요.">
            <Button label="다시 시도" onPress={reload} />
          </Notice>
        </View>
      </View>
    );
  }

  return (
    <FlatList
      style={styles.list}
      contentContainerStyle={styles.content}
      data={state.page.items}
      keyExtractor={(track) => String(track.id)}
      renderItem={({ item }) => <TrackRow track={item} />}
      ListHeaderComponent={header}
      ListEmptyComponent={<Notice message="아직 올라온 트랙이 없습니다." />}
      refreshControl={<RefreshControl refreshing={state.refreshing} onRefresh={reload} tintColor={t.kinds.audio.accent} />}
    />
  );
}

const makeStyles = (t: Theme) => {
  // 본문 폭(contentWidth)을 가운데에 둔다. 좁은 폰은 좌우 여백(gutter)만큼, 넓은 화면은 웹의 --content-max까지.
  const side = (t.width - t.contentWidth) / 2;
  return {
    screen: { flex: 1, backgroundColor: t.colorBg, paddingTop: t.safeTop, paddingHorizontal: side },
    column: { gap: t.space4 },
    list: { flex: 1, backgroundColor: t.colorBg },
    content: { paddingTop: t.safeTop, paddingBottom: t.safeBottom + t.space5, paddingHorizontal: side },
    header: { paddingTop: t.space4, paddingBottom: t.space3 },
  };
};
