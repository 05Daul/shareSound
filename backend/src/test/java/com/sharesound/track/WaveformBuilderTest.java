package com.sharesound.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.track.processing.WaveformBuilder;
import java.util.List;
import org.junit.jupiter.api.Test;

class WaveformBuilderTest {
    @Test
    void 무음은_모두_0이다() {
        WaveformBuilder b = new WaveformBuilder();
        for (int i = 0; i < 80_000; i++) b.add((short) 0);
        assertThat(b.build()).hasSize(100).containsOnly(0);
    }

    @Test
    void 샘플이_없어도_100개의_0이다() {
        assertThat(new WaveformBuilder().build()).hasSize(100).containsOnly(0);
    }

    @Test
    void 뒤쪽이_큰_소리면_뒤쪽_막대만_100이고_가장_큰_막대가_100이다() {
        WaveformBuilder b = new WaveformBuilder();
        for (int i = 0; i < 80_000; i++) b.add((short) (i < 40_000 ? 1000 : 20_000));
        List<Integer> bars = b.build();
        assertThat(bars).hasSize(100);
        assertThat(bars.subList(0, 50)).allMatch(v -> v == 5); // 1000/20000
        assertThat(bars.subList(50, 100)).containsOnly(100);
    }

    @Test
    void 음수_최소값도_처리한다() {
        WaveformBuilder b = new WaveformBuilder();
        for (int i = 0; i < 800; i++) b.add(Short.MIN_VALUE);
        assertThat(b.build()).hasSize(100).containsOnly(100);
    }

    @Test
    void 아주_짧아_블록이_100개보다_적어도_100개를_만든다() {
        WaveformBuilder b = new WaveformBuilder();
        for (int i = 0; i < 800; i++) b.add((short) (i % 2 == 0 ? 100 : -100)); // 블록 10개
        assertThat(b.build()).hasSize(100).containsOnly(100);
    }
}
