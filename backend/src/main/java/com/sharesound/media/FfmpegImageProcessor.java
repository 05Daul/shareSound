package com.sharesound.media;

import com.sharesound.media.ToolRunner.Run;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.springframework.stereotype.Component;

/** 다른 처리기와 같은 보안 규칙: 쉘 없이 실행, 입력 형식과 디코더 고정, 파일 외 프로토콜 차단, 제한 시간. */
@Component
public class FfmpegImageProcessor implements ImageProcessor {
    private static final int AVATAR_SIZE = 256;
    private static final int COVER_MAX = 1024;
    private static final long MAX_PIXELS = 40_000_000L;
    /**
     * JPEG에는 투명도가 없어 투명한 부분을 이 색 위에 합성한다. 웹의 아바타 자리 색(tokens.css --color-panel)과 같다.
     * 화면이 어두운 테마라 흰색은 밝은 사각형으로 튄다.
     */
    private static final String TRANSPARENT_BACKGROUND = "0x171b23";
    /** 알파를 배경색에 섞는다. 크기를 바꾸기 전에 합성해야 투명한 부분에 숨은 색이 가장자리로 번지지 않는다. */
    private static final String FLATTEN = "format=rgba,split[fg][bg];[bg]format=rgb24,drawbox=c=" + TRANSPARENT_BACKGROUND
            + ":t=fill[base];[base][fg]overlay=format=rgb,";

    private final ProcessingProperties props;
    private final ToolRunner runner;

    public FfmpegImageProcessor(ProcessingProperties props, ToolRunner runner) {
        this.props = props;
        this.runner = runner;
    }

    @Override
    public void render(Path in, UploadFormat format, Path out, Kind kind) {
        checkSize(in);
        String filter = FLATTEN + switch (kind) {
            case AVATAR -> "crop=w='min(iw,ih)':h='min(iw,ih)',scale=" + AVATAR_SIZE + ":" + AVATAR_SIZE
                    + ":flags=lanczos,format=yuvj420p";
            case COVER -> "scale=w='min(" + COVER_MAX + ",iw)':h='min(" + COVER_MAX + ",ih)'"
                    + ":force_original_aspect_ratio=decrease:flags=lanczos,format=yuvj420p";
        };
        List<String> cmd = List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-protocol_whitelist", "file", "-f", "image2", "-pattern_type", "none", "-c:v", decoder(format),
                "-i", in.toString(), "-frames:v", "1", "-vf", filter, "-map_metadata", "-1", "-q:v", "3",
                "-f", "image2", "-update", "1", out.toString());
        try (Run run = runner.start(cmd)) {
            run.process.getInputStream().readAllBytes();
            if (run.finish() != 0) throw new InvalidMediaException("올바른 이미지 파일이 아닙니다.");
        } catch (IOException e) {
            throw new MediaToolException("ffmpeg를 실행하지 못했습니다.", e);
        }
    }

    /** 디코딩하기 전에 헤더로 크기를 읽어 이미지 폭탄을 막는다. */
    private void checkSize(Path in) {
        List<String> cmd = List.of(props.ffprobePath(), "-v", "error", "-protocol_whitelist", "file",
                "-f", "image2", "-pattern_type", "none", "-select_streams", "v:0",
                "-show_entries", "stream=width,height", "-of", "csv=p=0", in.toString());
        String output;
        try (Run run = runner.start(cmd)) {
            output = new String(run.process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (run.finish() != 0) throw new InvalidMediaException("올바른 이미지 파일이 아닙니다.");
        } catch (IOException e) {
            throw new MediaToolException("ffprobe를 실행하지 못했습니다.", e);
        }
        String[] size = output.split(",");
        long width;
        long height;
        try {
            width = Long.parseLong(size[0].trim());
            height = Long.parseLong(size[1].trim());
        } catch (RuntimeException e) {
            throw new InvalidMediaException("이미지 크기를 읽을 수 없습니다.");
        }
        if (width <= 0 || height <= 0) throw new InvalidMediaException("이미지 크기를 읽을 수 없습니다.");
        if (width * height > MAX_PIXELS) throw new InvalidMediaException("이미지 해상도가 너무 큽니다.");
    }

    private static String decoder(UploadFormat format) {
        return switch (format) {
            case JPG -> "mjpeg";
            case PNG -> "png";
            case WEBP -> "webp";
            default -> throw new IllegalArgumentException("이미지 형식이 아닙니다: " + format);
        };
    }
}
