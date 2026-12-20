package com.sharesound.worker;

import com.sharesound.clip.ClipRepository;
import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.media.ProcessingProperties;
import com.sharesound.playcount.PlayCounter;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.processing.TrackProcessor;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * PROCESSING 트랙과 클립을 주기적으로 집어 처리한다. DB가 큐다.
 * 영상 변환은 CPU를 많이 써서 트랙과 따로 동시 처리 수를 둔다.
 */
@Configuration
@EnableScheduling
public class ProcessingWorker {
    private final TrackRepository tracks;
    private final ClipRepository clips;
    private final TrackProcessor trackProcessor;
    private final ClipProcessor clipProcessor;
    private final ProcessingProperties props;
    private final PlayCounter playCounter;
    private final ExecutorService trackPool;
    private final ExecutorService clipPool;

    public ProcessingWorker(TrackRepository tracks, ClipRepository clips, TrackProcessor trackProcessor,
                            ClipProcessor clipProcessor, ProcessingProperties props, PlayCounter playCounter) {
        this.tracks = tracks;
        this.clips = clips;
        this.trackProcessor = trackProcessor;
        this.clipProcessor = clipProcessor;
        this.props = props;
        this.playCounter = playCounter;
        this.trackPool = pool(props.concurrency(), "track-processing");
        this.clipPool = pool(props.clipConcurrency(), "clip-processing");
    }

    private static ExecutorService pool(int size, String name) {
        return Executors.newFixedThreadPool(size, r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    @Scheduled(fixedDelayString = "${sharesound.processing.poll-interval:5s}")
    void poll() {
        if (!props.enabled()) return;
        CompletableFuture<Integer> trackRun = CompletableFuture.supplyAsync(this::runOnce);
        runClipsOnce();
        trackRun.join();
    }

    /** 재생 수 중복 제거 기록 중 창이 끝난 것을 지운다. 지운 뒤에 다시 돌려도 결과가 같다. */
    @Scheduled(fixedDelayString = "${sharesound.play-count.purge-interval:10m}")
    void purgePlayLimits() {
        if (props.enabled()) playCounter.purgeExpired();
    }

    /** 트랙을 한 번 집어서 끝날 때까지 기다린다. 처리한 트랙 수를 돌려준다. */
    public int runOnce() {
        Instant staleBefore = Instant.now().minus(props.staleAfter());
        List<Long> ids = tracks.findProcessable(staleBefore, PageRequest.of(0, props.concurrency()));
        return runAll(ids, trackPool, trackProcessor::process);
    }

    /** 클립을 한 번 집어서 끝날 때까지 기다린다. 처리한 클립 수를 돌려준다. */
    public int runClipsOnce() {
        Instant staleBefore = Instant.now().minus(props.staleAfter());
        List<Long> ids = clips.findProcessable(staleBefore, PageRequest.of(0, props.clipConcurrency()));
        return runAll(ids, clipPool, clipProcessor::process);
    }

    private static int runAll(List<Long> ids, ExecutorService pool, Consumer<Long> action) {
        CompletableFuture.allOf(ids.stream()
                .map(id -> CompletableFuture.runAsync(() -> action.accept(id), pool))
                .toArray(CompletableFuture[]::new)).join();
        return ids.size();
    }

    @PreDestroy
    void shutdown() {
        trackPool.shutdown();
        clipPool.shutdown();
    }
}
