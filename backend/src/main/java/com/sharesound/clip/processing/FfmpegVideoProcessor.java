package com.sharesound.clip.processing;

import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.MediaToolException;
import com.sharesound.media.ProcessingProperties;
import com.sharesound.media.ToolRunner;
import com.sharesound.media.ToolRunner.Run;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * ffmpeg와 ffprobe를 쓰는 구현. 오디오 쪽과 같은 보안 규칙을 따른다.
 * 쉘 없이 인자 배열로 실행하고, 입력 형식을 확인된 값으로 고정하며, 파일 외 프로토콜을 막는다.
 * 쓰지 않을 디코더는 허용 목록으로 막아 ffmpeg가 읽는 코드를 줄인다.
 */
@Component
public class FfmpegVideoProcessor implements VideoProcessor {
    private static final int MIN_DURATION_SEC = 1;
    private static final int MAX_DURATION_SEC = 60;
    private static final long MAX_PIXELS = 3840L * 2160L;
    private static final int MAX_SHORT_SIDE = 720;
    /** 2열 포스터(폰 2~3배율)를 채우는 크기. 근거와 측정은 docs/architecture.md "영상(클립) 처리". */
    private static final int THUMB_SHORT_SIDE = 540;
    private static final Set<String> VIDEO_CODECS = Set.of("h264", "hevc", "vp8", "vp9");
    private static final Set<String> AUDIO_CODECS = Set.of("aac", "mp3", "opus", "vorbis");

    private final ProcessingProperties props;
    private final ToolRunner runner;

    public FfmpegVideoProcessor(ProcessingProperties props, ToolRunner runner) {
        this.props = props;
        this.runner = runner;
    }

    @Override
    public VideoInfo probe(Path file, UploadFormat format) {
        List<String> cmd = List.of(props.ffprobePath(), "-v", "error", "-protocol_whitelist", "file",
                "-f", demuxer(format),
                "-show_entries", "stream=index,codec_type,codec_name,width,height,avg_frame_rate,r_frame_rate"
                        + ":stream_disposition=attached_pic:format=duration",
                "-of", "compact", file.toString());
        String output;
        try (Run run = runner.start(cmd)) {
            output = new String(run.process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (run.finish() != 0) throw new InvalidMediaException("올바른 영상 파일이 아닙니다.");
        } catch (IOException e) {
            throw new MediaToolException("ffprobe를 실행하지 못했습니다.", e);
        }

        Map<String, String> videoStream = null;
        Map<String, String> audioStream = null;
        Map<String, String> container = new HashMap<>();
        for (String line : output.split("\\R")) {
            String[] parts = line.split("\\|");
            Map<String, String> fields = new HashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq > 0) fields.put(parts[i].substring(0, eq), parts[i].substring(eq + 1));
            }
            if (parts[0].equals("format")) container = fields;
            if (!parts[0].equals("stream")) continue;
            String type = fields.getOrDefault("codec_type", "");
            boolean coverArt = "1".equals(fields.get("disposition:attached_pic"));
            if (type.equals("video") && !coverArt && videoStream == null) videoStream = fields;
            if (type.equals("audio") && audioStream == null) audioStream = fields;
        }
        if (videoStream == null) throw new InvalidMediaException("영상 스트림이 없습니다.");
        String videoCodec = videoStream.getOrDefault("codec_name", "");
        if (!VIDEO_CODECS.contains(videoCodec)) {
            throw new InvalidMediaException("지원하지 않는 영상 코덱입니다: " + videoCodec);
        }
        if (audioStream == null) throw new InvalidMediaException("소리가 없는 영상은 올릴 수 없습니다.");
        String audioCodec = audioStream.getOrDefault("codec_name", "");
        if (!AUDIO_CODECS.contains(audioCodec)) {
            throw new InvalidMediaException("지원하지 않는 오디오 코덱입니다: " + audioCodec);
        }

        int width = intOr(videoStream.get("width"), 0);
        int height = intOr(videoStream.get("height"), 0);
        if (width <= 0 || height <= 0) throw new InvalidMediaException("영상 크기를 읽을 수 없습니다.");
        if ((long) width * height > MAX_PIXELS) throw new InvalidMediaException("해상도가 너무 큽니다. 4K 이하여야 합니다.");

        double seconds;
        try {
            seconds = Double.parseDouble(container.getOrDefault("duration", ""));
        } catch (NumberFormatException e) {
            throw new InvalidMediaException("영상 길이를 읽을 수 없습니다.");
        }
        VideoInfo info = new VideoInfo(videoCodec, intOr(videoStream.get("index"), 0), intOr(audioStream.get("index"), 1),
                width, height, frameRate(videoStream), seconds);
        if (info.durationSec() < MIN_DURATION_SEC || info.durationSec() > MAX_DURATION_SEC) {
            throw new InvalidMediaException("길이는 1초 이상 60초 이하여야 합니다.");
        }
        return info;
    }

    @Override
    public void transcode(Path in, Path out, VideoInfo info) {
        // 회전 정보는 ffmpeg가 먼저 적용한다.
        String scale = shrinkShortSide(MAX_SHORT_SIDE) + ",format=yuv420p";
        List<String> cmd = new ArrayList<>(List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-protocol_whitelist", "file", "-threads", threads(), "-f", demuxerOf(in), "-i", in.toString(),
                "-map", "0:" + info.videoIndex(), "-map", "0:" + info.audioIndex(), "-vf", scale));
        if (info.fps() > 30.5) cmd.addAll(List.of("-r", "30"));
        cmd.addAll(List.of("-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-profile:v", "high", "-threads", threads(),
                "-c:a", "aac", "-b:a", "128k", "-ac", "2", "-movflags", "+faststart", out.toString()));
        runAndCheck(cmd, "영상 변환에 실패했습니다.");
    }

    private String threads() {
        return String.valueOf(props.ffmpegThreads());
    }

    /** 짧은 변이 max를 넘으면 줄이고(키우지 않는다), 다른 변은 비율대로 짝수로 맞춘다. */
    private static String shrinkShortSide(int max) {
        return "scale=w='if(lt(iw,ih),min(" + max + ",iw),-2)':h='if(lt(iw,ih),-2,min(" + max + ",ih))'";
    }

    @Override
    public void thumbnail(Path video, Path out, int durationSec) {
        double at = Math.min(1.0, durationSec / 2.0);
        List<String> cmd = List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-ss", String.format(Locale.ROOT, "%.2f", at), "-protocol_whitelist", "file", "-f", "mov", "-i", video.toString(),
                "-frames:v", "1", "-vf", shrinkShortSide(THUMB_SHORT_SIDE), "-q:v", "4", "-update", "1", out.toString());
        runAndCheck(cmd, "썸네일을 만들지 못했습니다.");
    }

    private void runAndCheck(List<String> cmd, String failure) {
        try (Run run = runner.start(cmd)) {
            run.process.getInputStream().readAllBytes();
            if (run.finish() != 0) throw new MediaToolException(failure + " " + run.errorTail());
        } catch (IOException e) {
            throw new MediaToolException("ffmpeg를 실행하지 못했습니다.", e);
        }
    }

    private static String demuxer(UploadFormat format) {
        return switch (format) {
            case MP4, MOV -> "mov";
            case WEBM -> "matroska";
            default -> throw new IllegalArgumentException("영상 형식이 아닙니다: " + format);
        };
    }

    /** 처리기가 만든 임시 파일 이름(in.mp4, in.mov, in.webm)에서 입력 형식을 정한다. */
    private static String demuxerOf(Path in) {
        String name = in.getFileName().toString();
        return demuxer(UploadFormat.fromKey(name).orElseThrow(() -> new IllegalArgumentException("알 수 없는 입력 형식입니다: " + name)));
    }

    private static double frameRate(Map<String, String> stream) {
        for (String key : new String[]{"avg_frame_rate", "r_frame_rate"}) {
            String[] parts = stream.getOrDefault(key, "0/0").split("/");
            try {
                double num = Double.parseDouble(parts[0]);
                double den = parts.length > 1 ? Double.parseDouble(parts[1]) : 1;
                if (num > 0 && den > 0) return num / den;
            } catch (NumberFormatException ignored) {
                // 다음 키로 넘어간다.
            }
        }
        return 30.0;
    }

    private static int intOr(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
