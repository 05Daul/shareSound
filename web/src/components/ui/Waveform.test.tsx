import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Waveform } from "./Waveform";

describe("Waveform", () => {
  it("막대 값마다 막대를 그리고 0~100을 0~1 비율로 넘긴다", () => {
    render(<Waveform bars={[0, 50, 100]} label="파형" />);
    const bars = screen.getByRole("img", { name: "파형" }).querySelectorAll("i");
    expect(bars).toHaveLength(3);
    expect(bars[0]?.style.getPropertyValue("--level")).toBe("0");
    expect(bars[1]?.style.getPropertyValue("--level")).toBe("0.5");
    expect(bars[2]?.style.getPropertyValue("--level")).toBe("1");
  });

  it("범위를 벗어난 값은 0~100으로 맞춘다", () => {
    render(<Waveform bars={[-10, 250]} label="파형" />);
    const bars = screen.getByRole("img").querySelectorAll("i");
    expect(bars[0]?.style.getPropertyValue("--level")).toBe("0");
    expect(bars[1]?.style.getPropertyValue("--level")).toBe("1");
  });

  it("처리 중(막대 없음)에는 평평한 자리표시 막대를 그린다", () => {
    render(<Waveform bars={[]} label="처리 중" />);
    const wave = screen.getByRole("img", { name: "처리 중" });
    expect(wave).toHaveAttribute("data-flat", "true");
    expect(wave.querySelectorAll("i")).toHaveLength(40);
  });

  it("재생 위치가 있으면 그 앞 막대만 재생된 것으로 표시한다", () => {
    render(<Waveform bars={[10, 20, 30, 40]} progress={0.5} label="파형" />);
    const bars = Array.from(screen.getByRole("img").querySelectorAll("i"));
    expect(bars.map((b) => b.hasAttribute("data-played"))).toEqual([true, true, false, false]);
  });

  it("종류에 따라 data-kind를 단다(색은 CSS 변수가 정한다)", () => {
    render(<Waveform bars={[1]} kind="video" label="파형" />);
    expect(screen.getByRole("img")).toHaveAttribute("data-kind", "video");
  });
});
