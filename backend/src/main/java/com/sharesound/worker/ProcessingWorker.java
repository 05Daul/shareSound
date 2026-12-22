package com.sharesound.worker;

import com.sharesound.clip.ClipRepository;
import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.media.ProcessingJobs;
import com.sharesound.media.ProcessingProperties;
import com.sharesound.media.ProcessingQueue;
import com.sharesound.media.ToolRunner;
import com.sharesound.playcount.PlayCounter;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.processing.TrackProcessor;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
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
    private static final Duration STOP_WAIT = Duration.ofSeconds(10);

    private final ProcessingProperties props;
    private final PlayCounter playCounter;
    private final ToolRunner tools;
    private final Lane tracks;
    private final Lane clips;

    public ProcessingWorker(TrackRepository tracks, ClipRepository clips, TrackProcessor trackProcessor,
                            ClipProcessor clipProcessor, ProcessingProperties props, PlayCounter playCounter, ToolRunner tools) {
        this.props = props;
        this.playCounter = playCounter;
        this.tools = tools;
        this.tracks = new Lane("track-processing", tracks, trackProcessor::process, props.concurrency());
        this.clips = new Lane("clip-processing", clips, clipProcessor::process, props.clipConcurrency());
    }

    /**
     * 빈 자리만큼 맡기고 바로 돌아온다. 끝나기를 기다리면 긴 영상 하나가 트랙 처리와 다른 주기 작업을 모두 막는다
     * (가상 스레드를 켜면 fixedDelay 작업은 스케줄러 스레드 하나에서 차례로 돈다).
     */
    @Scheduled(fixedDelayString = "${sharesound.processing.poll-interval:5s}")
    void poll() {
        if (!props.enabled()) return;
        tracks.dispatch();
        clips.dispatch();
    }

    /** 재생 수 중복 제거 기록 중 창이 끝난 것을 지운다. 지운 뒤에 다시 돌려도 결과가 같다. */
    @Scheduled(fixedDelayString = "${sharesound.play-count.purge-interval:10m}")
    void purgePlayLimits() {
        if (props.enabled()) playCounter.purgeExpired();
    }

    /** 트랙을 한 번 집어서 끝날 때까지 기다린다. 맡긴 트랙 수를 돌려준다. */
    public int runOnce() {
        return joinAll(tracks.dispatch());
    }

    /** 클립을 한 번 집어서 끝날 때까지 기다린다. 맡긴 클립 수를 돌려준다. */
    public int runClipsOnce() {
        return joinAll(clips.dispatch());
    }

    private static int joinAll(List<CompletableFuture<Void>> jobs) {
        CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).join();
        return jobs.size();
    }

    /** 돌던 ffmpeg를 끝내고 잡은 행을 큐에 돌려놓은 뒤 꺼진다. 그대로 꺼지면 그 행은 stale-after(30분) 동안 멈춘다. */
    @PreDestroy
    void shutdown() throws InterruptedException {
        tracks.close();
        clips.close();
        tools.stopAll();
        tracks.awaitDone(STOP_WAIT);
        clips.awaitDone(STOP_WAIT);
    }

    /** 종류 하나의 처리 줄. 동시에 처리할 수만큼 자리가 있다. */
    private final class Lane {
        private final ProcessingQueue queue;
        private final Consumer<Long> action;
        private final Semaphore slots;
        private final ExecutorService pool;

        Lane(String name, ProcessingQueue queue, Consumer<Long> action, int size) {
            this.queue = queue;
            this.action = action;
            this.slots = new Semaphore(size);
            this.pool = Executors.newFixedThreadPool(size, r -> {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                return t;
            });
        }

        List<CompletableFuture<Void>> dispatch() {
            Instant staleBefore = Instant.now().minus(props.staleAfter());
            queue.failExhausted(staleBefore, props.maxAttempts(), ProcessingJobs.FAILED);
            int free = slots.drainPermits();
            if (free == 0) return List.of();
            List<Long> ids = List.of();
            try {
                ids = queue.findProcessable(staleBefore, props.maxAttempts(), PageRequest.of(0, free));
            } finally {
                slots.release(free - ids.size()); // 조회가 실패해도 자리를 돌려놓는다. 아니면 워커가 영영 멈춘다
            }
            // 아직 선점하지 못한 행을 다음 주기에 또 맡겨도 선점은 한 번만 성공한다.
            return ids.stream().map(id -> CompletableFuture.runAsync(() -> action.accept(id), pool)
                    .whenComplete((ok, error) -> slots.release())).toList();
        }

        void close() {
            pool.shutdown();
        }

        void awaitDone(Duration limit) throws InterruptedException {
            pool.awaitTermination(limit.toMillis(), TimeUnit.MILLISECONDS);
        }
    }
}
