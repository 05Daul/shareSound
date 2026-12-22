package com.sharesound.clip;

import com.sharesound.clip.processing.VideoInfo;
import com.sharesound.clip.processing.VideoProcessor;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.MediaToolException;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** ffmpeg 없이 상태 전이와 API를 시험하기 위한 가짜. 파일에 BADVIDEO가 들어 있으면 올바르지 않은 영상으로 본다. */
public class FakeVideoProcessor implements VideoProcessor {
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
    public VideoInfo probe(Path file, UploadFormat format) {
        Runnable probeHook = onProbe;
        if (probeHook != null) probeHook.run();
        try {
            if (new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains("BADVIDEO")) {
                throw new InvalidMediaException("올바른 영상 파일이 아닙니다.");
            }
        } catch (IOException e) {
            throw new MediaToolException("읽지 못했습니다.", e);
        }
        return new VideoInfo("h264", 0, 1, 1080, 1920, 30.0, 30.0);
    }

    @Override
    public void transcode(Path in, Path out, VideoInfo info) {
        Runnable hook = onTranscode;
        if (hook != null) hook.run();
        maybeFail();
        write(out, "fake-mp4");
    }

    @Override
    public void thumbnail(Path video, Path out, int durationSec) {
        maybeFail();
        write(out, "fake-jpg");
    }

    private static void write(Path out, String text) {
        try {
            Files.writeString(out, text);
        } catch (IOException e) {
            throw new MediaToolException("쓰지 못했습니다.", e);
        }
    }

    private synchronized void maybeFail() {
        if (failures > 0) {
            failures--;
            throw new MediaToolException("가짜 변환 실패");
        }
    }
}
