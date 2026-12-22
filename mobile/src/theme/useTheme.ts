import { useEffect, useMemo, useState } from "react";
import { AccessibilityInfo, StyleSheet, useWindowDimensions, type ImageStyle, type TextStyle, type ViewStyle } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { resolveTheme, type Theme } from "./theme";

function useReduceMotion(): boolean {
  const [reduce, setReduce] = useState(false);
  useEffect(() => {
    let alive = true;
    void AccessibilityInfo.isReduceMotionEnabled().then((v) => alive && setReduce(v));
    const sub = AccessibilityInfo.addEventListener("reduceMotionChanged", setReduce);
    return () => {
      alive = false;
      sub.remove();
    };
  }, []);
  return reduce;
}

/** 지금 화면의 테마. 창 너비, 안전 영역, 움직임 줄이기가 바뀌면 다시 계산한다(회전, 분할 화면 포함). */
export function useTheme(): Theme {
  const { width } = useWindowDimensions();
  const insets = useSafeAreaInsets();
  const reduceMotion = useReduceMotion();
  return useMemo(
    () => resolveTheme({ width, insets: { top: insets.top, right: insets.right, bottom: insets.bottom, left: insets.left }, reduceMotion }),
    [width, insets.top, insets.right, insets.bottom, insets.left, reduceMotion],
  );
}

/** 테마로 스타일을 만든다. 테마가 바뀔 때만 다시 만든다. */
export function useStyles<T extends Record<string, ViewStyle | TextStyle | ImageStyle>>(factory: (theme: Theme) => T): Readonly<T> {
  const theme = useTheme();
  // factory는 컴포넌트 밖에 두는 것을 전제로 테마만 의존성으로 둔다.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  return useMemo(() => StyleSheet.create(factory(theme)), [theme]);
}
