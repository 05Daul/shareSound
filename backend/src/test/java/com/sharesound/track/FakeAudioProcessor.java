package com.sharesound.track;

import com.sharesound.track.processing.AudioInfo;
import com.sharesound.track.processing.AudioProcessor;
import com.sharesound.media.MediaToolException;
import com.sharesound.media.InvalidMediaException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

/** ffmpeg 없이 상태 전이와 API를 시험하기 위한 가짜. 파일에 BADAUDIO가 들어 있으면 올바르지 않은 오디오로 본다. */
public class FakeAudioProcessor implements AudioProcessor {
    /** 앞으로 몇 번 실패시킬지. */
    public volatile int failures;
    /** 변환 도중에 실행할 동작(처리 중 삭제 같은 경합을 흉내 낸다). */
    public volatile Runnable onTranscode;
    /** 업로드 검사(ffprobe) 도중에 실행할 동작(업로드하는 사이의 계정 삭제 같은 경합을 흉내 낸다). */
    public volatile Runnable onProbe;

    public void reset() {
        failures = 0;
        onTranscode = null;
        onProbe = null;
    }

    @Override
    public AudioInfo probe(Path file, UploadFormat format) {
        Runnable probeHook = onProbe;
        if (probeHook != null) probeHook.run();
        try {
            if (new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains("BADAUDIO")) {
                throw new InvalidMediaException("올바른 오디오 파일이 아닙니다.");
            }
        } catch (IOException e) {
            throw new MediaToolException("읽지 못했습니다.", e);
        }
        return new AudioInfo("fake", 2, 44100, 200.0);
    }

    @Override
    public void transcodeToM4a(Path in, Path out, AudioInfo info) {
        Runnable hook = onTranscode;
        if (hook != null) hook.run();
        maybeFail();
        try {
            Files.writeString(out, "fake-m4a");
        } catch (IOException e) {
            throw new MediaToolException("쓰지 못했습니다.", e);
        }
    }

    @Override
    public void faststartM4a(Path in, Path out) {
        maybeFail();
        try {
            Files.copy(in, out);
        } catch (IOException e) {
            throw new MediaToolException("쓰지 못했습니다.", e);
        }
    }

    @Override
    public List<Integer> waveform(Path file, UploadFormat format) {
        maybeFail();
        return IntStream.range(0, 100).boxed().toList();
    }

    private synchronized void maybeFail() {
        if (failures > 0) {
            failures--;
            throw new MediaToolException("가짜 변환 실패");
        }
    }
}
