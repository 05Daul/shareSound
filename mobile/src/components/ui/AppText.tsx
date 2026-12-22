import { Text, type TextProps } from "react-native";
import { lineHeightFor, useStyles, type Theme } from "@/theme";

type Variant = "body" | "title" | "heading" | "sub";

/** 글자. 크기, 굵기, 색은 variant로만 정한다. */
export function AppText({ variant = "body", style, ...props }: TextProps & { variant?: Variant }) {
  const styles = useStyles(makeStyles);
  return <Text {...props} style={[styles[variant], style]} />;
}

const makeStyles = (t: Theme) => ({
  body: { color: t.colorInk, fontFamily: t.fontBody, fontSize: t.textMd, lineHeight: lineHeightFor(t.textMd) },
  title: {
    color: t.colorInk,
    fontFamily: t.fontBody,
    fontSize: t.textMd,
    lineHeight: lineHeightFor(t.textMd),
    fontWeight: t.weightBold,
  },
  heading: {
    color: t.colorInk,
    fontFamily: t.fontDisplay,
    fontSize: t.textXl,
    lineHeight: lineHeightFor(t.textXl),
    fontWeight: t.weightBold,
  },
  sub: { color: t.colorMuted, fontFamily: t.fontBody, fontSize: t.textXs, lineHeight: lineHeightFor(t.textXs) },
});
