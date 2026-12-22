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
        Clip clip = clips.findById(id).orElse(null);
        if (clip == null) return; // 잡은 직후에 삭제됐다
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

        if (clips.complete(id, videoKey, thumbKey) == 0) {
            if (!clips.existsById(id)) { // 처리하는 사이에 클립이 삭제됐다
                deleteQuietly(videoKey);
                deleteQuietly(thumbKey);
            }
            return;
        }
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
