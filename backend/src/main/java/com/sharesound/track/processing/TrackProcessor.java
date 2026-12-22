package com.sharesound.track.processing;

import com.sharesound.media.ProcessingJobs;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.Track;
import com.sharesound.track.TrackDtos;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.UploadFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 트랙 하나를 처리한다. wav는 m4a로 바꾸고, m4a는 재생 정보(moov)를 앞으로 옮기고(다시 인코딩하지 않음),
 * 모든 트랙의 파형을 만든 뒤 READY로 바꾼다. mp3는 그대로 둔다.
 * 모든 DB 갱신이 조건부라 같은 트랙을 다시 처리하거나 동시에 처리해도 결과가 같다.
 * 지운 트랙은 새로 선점하지 않는다. 선점한 뒤에 지워지면 끝까지 처리한다(소프트 딜리트라 행이 남고, 되살리면 READY다).
 */
@Service
public class TrackProcessor {
    private static final Logger log = LoggerFactory.getLogger(TrackProcessor.class);

    private final TrackRepository tracks;
    private final FileStorage storage;
    private final AudioProcessor audio;
    private final ProcessingJobs jobs;

    public TrackProcessor(TrackRepository tracks, FileStorage storage, AudioProcessor audio, ProcessingJobs jobs) {
        this.tracks = tracks;
        this.storage = storage;
        this.audio = audio;
        this.jobs = jobs;
    }

    public void process(Long id) {
        String derivedKey = "tracks/audio/derived/" + id + ".m4a";
        jobs.process(tracks, "트랙", id, new ProcessingJobs.Job() {
            @Override
            public void run(Path dir) throws Exception {
                convert(id, derivedKey, dir);
            }

            @Override
            public void discard() {
                deleteQuietly(derivedKey);
            }
        });
    }

    private void convert(Long id, String derivedKey, Path dir) throws IOException {
        Track track = tracks.findAnyById(id).orElse(null);
        if (track == null) return; // 행이 없다(삭제는 소프트 딜리트라 보통은 없는 일이다)
        String sourceKey = track.getAudioKey();
        UploadFormat format = UploadFormat.fromKey(sourceKey)
                .orElseThrow(() -> new IllegalStateException("알 수 없는 저장 형식입니다: " + sourceKey));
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
            try (InputStream converted = Files.newInputStream(out)) {
                storage.put(derivedKey, converted);
            }
            finalKey = derivedKey;
        }
        List<Integer> waveform = audio.waveform(in, format);

        // 0이면 다른 워커가 먼저 끝냈다. 결과 키가 같아 그 행이 이 파일을 가리키므로 지우지 않는다.
        // 행은 지워지지 않으므로(소프트 딜리트) 예전의 "행이 없으면 결과를 지운다"는 더 필요 없다.
        if (tracks.complete(id, finalKey, TrackDtos.formatWaveform(waveform)) == 0) return;
        if (!finalKey.equals(sourceKey)) deleteQuietly(sourceKey);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (IOException e) {
            log.warn("파일을 지우지 못했습니다. key={}", key, e);
        }
    }
}
