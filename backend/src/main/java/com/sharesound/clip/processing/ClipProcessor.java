package com.sharesound.clip.processing;

import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.media.ProcessingJobs;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 클립 하나를 처리한다. 영상을 H.264 mp4로 바꾸고 썸네일을 만든 뒤 READY로 바꾼다.
 * TrackProcessor와 같은 규칙이다. 모든 DB 갱신이 조건부라 다시 처리하거나 동시에 처리해도 결과가 같다.
 * 지운 클립은 새로 선점하지 않고, 선점한 뒤에 지워지면 끝까지 처리한다.
 */
@Service
public class ClipProcessor {
    private static final Logger log = LoggerFactory.getLogger(ClipProcessor.class);

    private final ClipRepository clips;
    private final FileStorage storage;
    private final VideoProcessor video;
    private final ProcessingJobs jobs;

    public ClipProcessor(ClipRepository clips, FileStorage storage, VideoProcessor video, ProcessingJobs jobs) {
        this.clips = clips;
        this.storage = storage;
        this.video = video;
        this.jobs = jobs;
    }

    public void process(Long id) {
        String videoKey = "clips/video/derived/" + id + ".mp4";
        String thumbKey = "clips/thumb/" + id + ".jpg";
        jobs.process(clips, "클립", id, new ProcessingJobs.Job() {
            @Override
            public void run(Path dir) throws Exception {
                convert(id, videoKey, thumbKey, dir);
            }

            @Override
            public void discard() {
                deleteQuietly(videoKey);
                deleteQuietly(thumbKey);
            }
        });
    }

    private void convert(Long id, String videoKey, String thumbKey, Path dir) throws IOException {
        Clip clip = clips.findAnyById(id).orElse(null);
        if (clip == null) return; // 행이 없다(삭제는 소프트 딜리트라 보통은 없는 일이다)
        String sourceKey = clip.getVideoKey();
        UploadFormat format = UploadFormat.fromKey(sourceKey)
                .orElseThrow(() -> new IllegalStateException("알 수 없는 저장 형식입니다: " + sourceKey));
        Path in = dir.resolve("in." + format.extension());
        try (InputStream source = storage.open(sourceKey)) {
            Files.copy(source, in);
        }
        VideoInfo info = video.probe(in, format);

        Path out = dir.resolve("out.mp4");
        video.transcode(in, out, info);
        Path thumb = dir.resolve("thumb.jpg");
        video.thumbnail(out, thumb, info.durationSec());

        try (InputStream converted = Files.newInputStream(out)) {
            storage.put(videoKey, converted);
        }
        try (InputStream picture = Files.newInputStream(thumb)) {
            storage.put(thumbKey, picture);
        }

        // 0이면 다른 워커가 먼저 끝냈다. 결과 키가 같아 그 행이 이 파일을 가리키므로 지우지 않는다.
        if (clips.complete(id, videoKey, thumbKey) == 0) return;
        deleteQuietly(sourceKey);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (IOException e) {
            log.warn("파일을 지우지 못했습니다. key={}", key, e);
        }
    }
}
