import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { usePolling } from "./usePolling";

type Item = { status: "PROCESSING" | "READY" | "FAILED" };
const hasProcessing = (items: Item[]) => items.some((i) => i.status === "PROCESSING");

/** 부를 때마다 responses를 차례로 돌려주고, 끝나면 마지막 것을 계속 돌려준다. */
function loader(...responses: Item[][]) {
  let i = 0;
  return vi.fn(async () => responses[Math.min(i++, responses.length - 1)] ?? []);
}

function setVisibility(state: "visible" | "hidden") {
  Object.defineProperty(document, "visibilityState", { configurable: true, get: () => state });
  document.dispatchEvent(new Event("visibilitychange"));
}

/** 타이머를 ms만큼 돌리고 그 사이의 load가 끝나기를 기다린다. */
async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

beforeEach(() => {
  vi.useFakeTimers();
  setVisibility("visible");
});
afterEach(() => vi.useRealTimers());

describe("usePolling", () => {
  it("처리 중인 항목이 있으면 간격마다 다시 부르고, 모두 끝나면 멈춘다", async () => {
    const load = loader([{ status: "PROCESSING" }], [{ status: "PROCESSING" }], [{ status: "READY" }]);
    const { result } = renderHook(() => usePolling(load, hasProcessing, 1000));
    await advance(0);
    expect(result.current.value).toEqual([{ status: "PROCESSING" }]);

    await advance(1000);
    await advance(1000);
    expect(result.current.value).toEqual([{ status: "READY" }]);
    expect(load).toHaveBeenCalledTimes(3);

    await advance(10_000);
    expect(load).toHaveBeenCalledTimes(3);
  });

  it("처음부터 처리 중인 항목이 없으면 한 번만 부른다", async () => {
    const load = loader([{ status: "READY" }, { status: "FAILED" }]);
    renderHook(() => usePolling(load, hasProcessing, 1000));
    await advance(10_000);
    expect(load).toHaveBeenCalledTimes(1);
  });

  it("탭이 숨겨진 동안에는 부르지 않고, 다시 보이면 바로 이어 간다", async () => {
    const load = loader([{ status: "PROCESSING" }], [{ status: "READY" }]);
    renderHook(() => usePolling(load, hasProcessing, 1000));
    await advance(0);
    setVisibility("hidden");

    await advance(10_000);
    expect(load).toHaveBeenCalledTimes(1);

    await act(async () => setVisibility("visible"));
    await advance(0);
    expect(load).toHaveBeenCalledTimes(2);
  });

  it("화면을 떠나면 더 부르지 않는다", async () => {
    const load = loader([{ status: "PROCESSING" }]);
    const { unmount } = renderHook(() => usePolling(load, hasProcessing, 1000));
    await advance(0);
    unmount();
    await advance(10_000);
    expect(load).toHaveBeenCalledTimes(1);
  });

  it("실패하면 알리고 같은 간격으로 다시 시도한다", async () => {
    const load = vi.fn<() => Promise<Item[]>>().mockRejectedValueOnce(new Error("x")).mockResolvedValue([{ status: "READY" }]);
    const { result } = renderHook(() => usePolling(load, hasProcessing, 1000));
    await advance(0);
    expect(result.current.failed).toBe(true);

    await advance(1000);
    expect(result.current).toEqual({ value: [{ status: "READY" }], failed: false });
  });
});
