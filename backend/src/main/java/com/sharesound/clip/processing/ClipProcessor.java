package com.sharesound.clip.processing;

import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.media.ProcessingProperties;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 클립 하나를 처리한다. 영상을 H.264 mp4로 바꾸고 썸네일을 만든 뒤 READY로 바꾼다.
 * TrackProcessor와 같은 규칙이다. 모든 DB 갱신이 조건부라 다시 처리하거나 동시에 처리해도 결과가 같다.
 */
@Service
public class ClipProcessor {
    private static final Logger log = LoggerFactory.getLogger(ClipProcessor.class);

    private final ClipRepository clips;
    private final FileStorage storage;
    private final VideoProcessor video;
    private final ProcessingProperties props;

    public ClipProcessor(ClipRepository clips, FileStorage storage, VideoProcessor video, ProcessingProperties props) {
        this.clips = clips;
        this.storage = storage;
        this.video = video;
        this.props = props;
    }

    public void process(Long id) {
        Instant now = Instant.now();
        if (clips.claim(id, now, now.minus(props.staleAfter())) == 0) return; // 남이 잡았거나 이미 끝났다
        Clip clip = clips.findById(id).orElse(null);
        if (clip == null) return;

        String sourceKey = clip.getVideoKey();
        String videoKey = "clips/video/derived/" + id + ".mp4";
        String thumbKey = "clips/thumb/" + id + ".jpg";
        boolean wrote = false;
        Path dir = null;
        try {
            UploadFormat format = UploadFormat.fromKey(sourceKey)
                    .orElseThrow(() -> new IllegalStateException("알 수 없는 저장 형식입니다: " + sourceKey));
            dir = Files.createTempDirectory("sharesound-");
            Path in = dir.resolve("in." + format.extension());
            try (InputStream source = storage.open(sourceKey)) {
                Files.copy(source, in);
            }
            VideoInfo info = video.probe(in, format);

            Path out = dir.resolve("out.mp4");
            video.transcode(in, out, info);
            Path thumb = dir.resolve("thumb.jpg");
            video.thumbnail(out, thumb, info.durationSec());

            wrote = true;
            try (InputStream converted = Files.newInputStream(out)) {
                storage.put(videoKey, converted);
            }
            try (InputStream picture = Files.newInputStream(thumb)) {
                storage.put(thumbKey, picture);
            }

            if (clips.complete(id, videoKey, thumbKey) == 0) {
                deleteQuietly(videoKey); // 처리하는 사이에 클립이 삭제됐다
                deleteQuietly(thumbKey);
                return;
            }
            deleteQuietly(sourceKey);
        } catch (Exception e) {
            handleFailure(id, clip.getAttempts(), wrote ? videoKey : null, wrote ? thumbKey : null, e);
        } finally {
            deleteRecursively(dir);
        }
    }

    private void handleFailure(Long id, int attempts, String videoKey, String thumbKey, Exception e) {
        String reason = reasonOf(e);
        if (attempts >= props.maxAttempts()) {
            log.error("클립 {} 처리에 {}번 실패해 FAILED로 둡니다.", id, attempts, e);
            deleteQuietly(videoKey);
            deleteQuietly(thumbKey);
            clips.fail(id, reason);
        } else {
            log.warn("클립 {} 처리 실패({}/{}). 다시 시도합니다. {}", id, attempts, props.maxAttempts(), reason);
            clips.release(id, reason);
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
