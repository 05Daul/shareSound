package com.sharesound.track.processing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 16비트 샘플을 한 줄로 받아 막대 {@value #BARS}개로 줄인다.
 * 10ms(80샘플) 블록마다 최대 진폭을 모으고, 블록을 막대 수만큼 균등하게 묶어 최대값을 취한 뒤
 * 가장 큰 막대가 100이 되도록 맞춘다.
 */
public final class WaveformBuilder {
    public static final int BARS = 100;
    static final int BLOCK_SAMPLES = 80;

    private int[] blockPeaks = new int[1024];
    private int blocks;
    private int currentPeak;
    private int currentCount;

    public void add(short sample) {
        currentPeak = Math.max(currentPeak, Math.abs((int) sample));
        if (++currentCount == BLOCK_SAMPLES) flushBlock();
    }

    private void flushBlock() {
        if (blocks == blockPeaks.length) blockPeaks = Arrays.copyOf(blockPeaks, blocks * 2);
        blockPeaks[blocks++] = currentPeak;
        currentPeak = 0;
        currentCount = 0;
    }

    public List<Integer> build() {
        if (currentCount > 0) flushBlock();
        if (blocks == 0) return new ArrayList<>(java.util.Collections.nCopies(BARS, 0));
        int[] bars = new int[BARS];
        int max = 0;
        for (int b = 0; b < BARS; b++) {
            int start = (int) ((long) b * blocks / BARS);
            int end = Math.max(start + 1, (int) ((long) (b + 1) * blocks / BARS));
            int peak = 0;
            for (int i = start; i < Math.min(end, blocks); i++) peak = Math.max(peak, blockPeaks[i]);
            bars[b] = peak;
            max = Math.max(max, peak);
        }
        List<Integer> result = new ArrayList<>(BARS);
        for (int peak : bars) result.add(max == 0 ? 0 : (int) Math.round(peak * 100.0 / max));
        return result;
    }
}
