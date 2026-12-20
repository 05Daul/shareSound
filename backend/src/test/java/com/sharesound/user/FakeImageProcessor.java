package com.sharesound.user;

import com.sharesound.media.ImageProcessor;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.MediaToolException;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** ffmpeg 없이 API를 시험하기 위한 가짜. 입력에 BADIMAGE가 들어 있으면 올바르지 않은 이미지로 본다. */
public class FakeImageProcessor implements ImageProcessor {
    @Override
    public void render(Path in, UploadFormat format, Path out, Kind kind) {
        try {
            if (new String(Files.readAllBytes(in), StandardCharsets.ISO_8859_1).contains("BADIMAGE")) {
                throw new InvalidMediaException("올바른 이미지 파일이 아닙니다.");
            }
            Files.writeString(out, "fake-avatar-" + System.nanoTime());
        } catch (IOException e) {
            throw new MediaToolException("쓰지 못했습니다.", e);
        }
    }
}
