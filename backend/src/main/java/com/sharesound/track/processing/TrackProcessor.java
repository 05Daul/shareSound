package com.sharesound.track.processing;

import com.sharesound.media.ProcessingProperties;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.Track;
import com.sharesound.track.TrackDtos;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 트랙 하나를 처리한다. wav는 m4a로 바꾸고, m4a는 재생 정보(moov)를 앞으로 옮기고(다시 인코딩하지 않음),
 * 모든 트랙의 파형을 만든 뒤 READY로 바꾼다. mp3는 그대로 둔다.
 * 모든 DB 갱신이 조건부라 같은 트랙을 다시 처리하거나 동시에 처리해도 결과가 같다.
 */
@Service
public class TrackProcessor {
    private static final Logger log = LoggerFactory.getLogger(TrackProcessor.class);

    private final TrackRepository tracks;
    private final FileStorage storage;
    private final AudioProcessor audio;
    private final ProcessingProperties props;

    public TrackProcessor(TrackRepository tracks, FileStorage storage, AudioProcessor audio, ProcessingProperties props) {
        this.tracks = tracks;
        this.storage = storage;
        this.audio = audio;
        this.props = props;
    }

    public void process(Long id) {
        Instant now = Instant.now();
        if (tracks.claim(id, now, now.minus(props.staleAfter())) == 0) return; // 남이 잡았거나 이미 끝났다
        Track track = tracks.findById(id).orElse(null);
        if (track == null) return;

        String sourceKey = track.getAudioKey();
        String derivedKey = null;
        Path dir = null;
        try {
            UploadFormat format = UploadFormat.fromKey(sourceKey)
                    .orElseThrow(() -> new IllegalStateException("알 수 없는 저장 형식입니다: " + sourceKey));
            dir = Files.createTempDirectory("sharesound-");
            Path in = dir.resolve("in." + format.extension());
            try (InputStream source = storage.open(sourceKey)) {
                Files.copy(source, in);
            }
            AudioInfo info = audio.probe(in, format);

            String finalKey = sourceKey;
            if (format == UploadFormat.WAV || format == UploadFormat.M4A) {
                Path out = dir.resolve("out.m4a");
                if (format == UploadFormat.WAV) audio.transcodeToM4a(in, out, info);
                else audio.faststartM4a(in, out);
                derivedKey = "tracks/audio/derived/" + id + ".m4a";
                try (InputStream converted = Files.newInputStream(out)) {
                    storage.put(derivedKey, converted);
                }
                finalKey = derivedKey;
            }
            List<Integer> waveform = audio.waveform(in, format);

            if (tracks.complete(id, finalKey, TrackDtos.formatWaveform(waveform)) == 0) {
                deleteQuietly(derivedKey); // 처리하는 사이에 트랙이 삭제됐다
                return;
            }
            if (!finalKey.equals(sourceKey)) deleteQuietly(sourceKey);
        } catch (Exception e) {
            handleFailure(id, track.getAttempts(), derivedKey, e);
        } finally {
            deleteRecursively(dir);
        }
    }

    private void handleFailure(Long id, int attempts, String derivedKey, Exception e) {
        String reason = reasonOf(e);
        if (attempts >= props.maxAttempts()) {
            log.error("트랙 {} 처리에 {}번 실패해 FAILED로 둡니다.", id, attempts, e);
            deleteQuietly(derivedKey);
            tracks.fail(id, reason);
        } else {
            log.warn("트랙 {} 처리 실패({}/{}). 다시 시도합니다. {}", id, attempts, props.maxAttempts(), reason);
            tracks.release(id, reason);
        }
    }

    private static String reasonOf(Exception e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return message.length() <= 500 ? message : message.substring(message.length() - 500);
    }

    private void deleteQuietly(String key) {
        if (key == null) return;
        try {
            storage.delete(key);
        } catch (IOException e) {
            log.warn("파일을 지우지 못했습니다. key={}", key, e);
        }
    }

    private static void deleteRecursively(Path dir) {
        if (dir == null) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            log.warn("임시 폴더를 지우지 못했습니다. {}", dir, e);
        }
    }
}
