import { renderHook } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { usePlayCount } from "./usePlayCount";

/** jsdom은 미디어를 재생하지 못하므로 위치와 상태를 직접 바꾸고 브라우저가 보내는 이벤트를 흉내 낸다. */
function fakeMedia() {
  const el = document.createElement("audio");
  const state = { currentTime: 0, paused: true, seeking: false };
  Object.defineProperty(el, "currentTime", { configurable: true, get: () => state.currentTime });
  Object.defineProperty(el, "paused", { get: () => state.paused });
  Object.defineProperty(el, "seeking", { get: () => state.seeking });
  const fire = (type: string) => el.dispatchEvent(new Event(type));
  return {
    el,
    play() {
      state.paused = false;
      fire("play");
      fire("timeupdate");
    },
    pause() {
      state.paused = true;
      fire("pause");
    },
    /** 0.25초 간격으로 timeupdate를 보내며 seconds만큼 재생한다. */
    advance(seconds: number) {
      for (let t = 0; t < seconds; t += 0.25) {
        state.currentTime += 0.25;
        fire("timeupdate");
      }
    },
    seek(to: number) {
      state.seeking = true;
      fire("seeking");
      state.currentTime = to;
      state.seeking = false;
      fire("timeupdate");
      fire("seeked");
    },
  };
}

function setup() {
  const media = fakeMedia();
  const report = vi.fn();
  renderHook(() => usePlayCount({ current: media.el }, report));
  return { media, report };
}

describe("usePlayCount", () => {
  it("5초를 채우기 전에는 보내지 않는다", () => {
    const { media, report } = setup();
    media.play();
    media.advance(4.75);
    expect(report).not.toHaveBeenCalled();
  });

  it("누적 5초가 되면 한 번만 보낸다(멈췄다 다시 재생해도 이어서 센다)", () => {
    const { media, report } = setup();
    media.play();
    media.advance(3);
    media.pause();
    media.play();
    media.advance(2);
    expect(report).toHaveBeenCalledTimes(1);
    media.advance(30);
    media.pause();
    media.play();
    media.advance(10);
    expect(report).toHaveBeenCalledTimes(1);
  });

  it("탐색으로 건너뛴 시간은 누적하지 않는다", () => {
    const { media, report } = setup();
    media.play();
    media.advance(2);
    media.seek(120);
    media.advance(2);
    expect(report).not.toHaveBeenCalled();
    media.advance(1);
    expect(report).toHaveBeenCalledTimes(1);
  });

  it("짧게 여러 번 건너뛰어도 건너뛴 만큼은 누적하지 않는다", () => {
    const { media, report } = setup();
    media.play();
    media.advance(1);
    for (let i = 0; i < 10; i++) media.seek(media.el.currentTime + 1.5);
    media.advance(3.75);
    expect(report).not.toHaveBeenCalled();
    media.advance(0.25);
    expect(report).toHaveBeenCalledTimes(1);
  });

  it("seeking 이벤트 없이 위치가 크게 뛰어도 들은 시간으로 치지 않는다", () => {
    const { media, report } = setup();
    media.play();
    media.advance(1);
    media.seek(0);
    media.advance(1);
    // 재생 중 timeupdate만 오고 위치가 60초 앞으로 뛴 경우
    Object.defineProperty(media.el, "currentTime", { get: () => 61 });
    media.el.dispatchEvent(new Event("timeupdate"));
    expect(report).not.toHaveBeenCalled();
  });

  it("멈춘 동안 흐른 시간은 세지 않는다", () => {
    const { media, report } = setup();
    media.play();
    media.advance(4);
    media.pause();
    media.advance(10); // 멈춘 상태의 timeupdate(예: 탐색 후)
    expect(report).not.toHaveBeenCalled();
  });
});
