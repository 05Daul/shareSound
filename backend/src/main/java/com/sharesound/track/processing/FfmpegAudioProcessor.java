package com.sharesound.track.processing;

import com.sharesound.media.MediaToolException;
import com.sharesound.media.InvalidMediaException;
import com.sharesound.media.ProcessingProperties;
import com.sharesound.media.ToolRunner;
import com.sharesound.media.ToolRunner.Run;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * ffmpeg와 ffprobe를 쓰는 구현. 쉘을 거치지 않고 인자 배열로 실행하며,
 * 입력 형식을 확인된 값으로 고정하고 파일 외의 프로토콜은 막는다(파일 안에 심은 재생목록이나 URL을 따라가지 않게).
 */
@Component
public class FfmpegAudioProcessor implements AudioProcessor {
    private static final int MIN_DURATION_SEC = 1;
    private static final int MAX_DURATION_SEC = 3600;
    private static final int WAVEFORM_RATE = 8000;

    private final ProcessingProperties props;
    private final ToolRunner runner;

    public FfmpegAudioProcessor(ProcessingProperties props, ToolRunner runner) {
        this.props = props;
        this.runner = runner;
    }

    @Override
    public AudioInfo probe(Path file, UploadFormat format) {
        List<String> cmd = List.of(props.ffprobePath(), "-v", "error", "-protocol_whitelist", "file",
                "-f", demuxer(format),
                "-show_entries", "stream=codec_type,codec_name,channels,sample_rate:stream_disposition=attached_pic:format=duration",
                "-of", "compact", file.toString());
        String output;
        try (Run run = runner.start(cmd)) {
            output = new String(run.process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (run.finish() != 0) throw new InvalidMediaException("올바른 오디오 파일이 아닙니다.");
        } catch (IOException e) {
            throw new MediaToolException("ffprobe를 실행하지 못했습니다.", e);
        }

        Map<String, String> audioStream = null;
        Map<String, String> format0 = new HashMap<>();
        for (String line : output.split("\\R")) {
            String[] parts = line.split("\\|");
            Map<String, String> fields = new HashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq > 0) fields.put(parts[i].substring(0, eq), parts[i].substring(eq + 1));
            }
            if (parts[0].equals("format")) format0 = fields;
            if (!parts[0].equals("stream")) continue;
            String type = fields.getOrDefault("codec_type", "");
            boolean coverArt = "1".equals(fields.get("disposition:attached_pic"));
            if (type.equals("video") && !coverArt) throw new InvalidMediaException("영상이 들어 있는 파일은 올릴 수 없습니다.");
            if (type.equals("audio") && audioStream == null) audioStream = fields;
        }
        if (audioStream == null) throw new InvalidMediaException("오디오 스트림이 없습니다.");

        String codec = audioStream.getOrDefault("codec_name", "");
        boolean codecOk = switch (format) {
            case WAV -> codec.startsWith("pcm_");
            case MP3 -> codec.equals("mp3");
            case M4A -> codec.equals("aac");
            default -> false;
        };
        if (!codecOk) throw new InvalidMediaException("지원하지 않는 오디오 코덱입니다: " + codec);

        double seconds;
        try {
            seconds = Double.parseDouble(format0.getOrDefault("duration", ""));
        } catch (NumberFormatException e) {
            throw new InvalidMediaException("오디오 길이를 읽을 수 없습니다.");
        }
        AudioInfo info = new AudioInfo(codec, intOr(audioStream.get("channels"), 2),
                intOr(audioStream.get("sample_rate"), 44100), seconds);
        if (info.durationSec() < MIN_DURATION_SEC || info.durationSec() > MAX_DURATION_SEC) {
            throw new InvalidMediaException("길이는 1초 이상 60분 이하여야 합니다.");
        }
        return info;
    }

    @Override
    public void transcodeToM4a(Path in, Path out, AudioInfo info) {
        int channels = Math.min(Math.max(info.channels(), 1), 2);
        int bitrate = Math.min(256, 128 * channels);
        List<String> cmd = new ArrayList<>(List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-protocol_whitelist", "file", "-f", "wav", "-i", in.toString(),
                "-vn", "-map", "0:a:0", "-c:a", "aac", "-b:a", bitrate + "k", "-ac", String.valueOf(channels)));
        if (info.sampleRate() > 48000) cmd.addAll(List.of("-ar", "48000"));
        cmd.addAll(List.of("-movflags", "+faststart", out.toString()));
        run(cmd);
    }

    /** 오디오 스트림만 그대로 복사한다(-c copy). 디코딩하지 않으므로 음질이 변하지 않고, 커버 그림 스트림은 버린다. */
    @Override
    public void faststartM4a(Path in, Path out) {
        run(List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-protocol_whitelist", "file", "-f", "mov", "-i", in.toString(),
                "-vn", "-map", "0:a:0", "-c", "copy", "-movflags", "+faststart", out.toString()));
    }

    private void run(List<String> cmd) {
        try (Run run = runner.start(cmd)) {
            run.process.getInputStream().readAllBytes();
            if (run.finish() != 0) throw new MediaToolException("ffmpeg 변환에 실패했습니다. " + run.errorTail());
        } catch (IOException e) {
            throw new MediaToolException("ffmpeg를 실행하지 못했습니다.", e);
        }
    }

    @Override
    public List<Integer> waveform(Path file, UploadFormat format) {
        List<String> cmd = List.of(props.ffmpegPath(), "-nostdin", "-hide_banner", "-loglevel", "error",
                "-protocol_whitelist", "file", "-f", demuxer(format), "-i", file.toString(),
                "-vn", "-map", "0:a:0", "-ac", "1", "-ar", String.valueOf(WAVEFORM_RATE), "-f", "s16le", "pipe:1");
        WaveformBuilder builder = new WaveformBuilder();
        try (Run run = runner.start(cmd); InputStream in = run.process.getInputStream()) {
            byte[] buffer = new byte[1 << 16];
            int carry = -1;
            int read;
            while ((read = in.read(buffer)) > 0) {
                int i = 0;
                if (carry >= 0) {
                    builder.add((short) ((buffer[0] << 8) | carry));
                    carry = -1;
                    i = 1;
                }
                for (; i + 1 < read; i += 2) builder.add((short) ((buffer[i + 1] << 8) | (buffer[i] & 0xFF)));
                if (i < read) carry = buffer[i] & 0xFF;
            }
            if (run.finish() != 0) throw new MediaToolException("파형 계산에 실패했습니다. " + run.errorTail());
        } catch (IOException e) {
            throw new MediaToolException("ffmpeg를 실행하지 못했습니다.", e);
        }
        return builder.build();
    }

    private static String demuxer(UploadFormat format) {
        return switch (format) {
            case WAV -> "wav";
            case MP3 -> "mp3";
            case M4A -> "mov";
            default -> throw new IllegalArgumentException("오디오 형식이 아닙니다: " + format);
        };
    }

    private static int intOr(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
