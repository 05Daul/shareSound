package com.sharesound.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.OwnDatabase;
import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.clip.FakeVideoConfig;
import com.sharesound.clip.FakeVideoProcessor;
import com.sharesound.media.MediaToolException;
import com.sharesound.media.ProcessingJobs;
import com.sharesound.media.ToolRunner;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.FakeAudioConfig;
import com.sharesound.track.Track;
import com.sharesound.track.TrackRepository;
import com.sharesound.track.TrackStatus;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/** 주기 작업을 실제로 돌려, 줄끼리 막지 않는 것과 종료, 반복해서 죽는 파일을 확인한다. */
@SpringBootTest(properties = {"sharesound.processing.enabled=true", "sharesound.processing.poll-interval=100ms"})
@Import({FakeAudioConfig.class, FakeVideoConfig.class, OwnDatabase.CleanFirst.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ProcessingWorkerTest {
    @Autowired ClipRepository clips;
    @Autowired TrackRepository tracks;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;
    @Autowired FakeVideoProcessor video;
    @Autowired ProcessingWorker worker;
    @Autowired ToolRunner tools;
    @Autowired JdbcTemplate jdbc;

    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;

    private User user;

    /** 워커는 DB의 처리 중인 행을 모두 집으므로 다른 시험의 행과 섞이지 않게 따로 둔 DB를 쓴다. 메서드마다 비운 채 시작한다. */
    @DynamicPropertySource
    static void ownDatabase(DynamicPropertyRegistry registry) {
        OwnDatabase.use(registry, "worker");
    }

    @BeforeEach
    void setUp() {
        user = users.save(new User("w"));
    }

    private Clip newClip() throws IOException {
        String key = "clips/video/" + UUID.randomUUID() + ".mov";
        storage.put(key, new ByteArrayInputStream("source".getBytes()));
        return clips.save(new Clip(user, null, "c", key, 10));
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long limit = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!done.getAsBoolean()) {
            assertThat(System.nanoTime()).as("5초 안에 끝나야 한다").isLessThan(limit);
            Thread.sleep(20);
        }
    }

    @Test
    void 긴_영상을_변환하는_동안에도_트랙은_처리된다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        video.onTranscode = () -> {
            started.countDown();
            try {
                finish.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        Clip clip = newClip();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        for (int i = 0; i < 3; i++) { // 여러 주기에 걸쳐서도 계속 처리된다
            String key = "tracks/audio/" + UUID.randomUUID() + ".mp3";
            storage.put(key, new ByteArrayInputStream("source".getBytes()));
            Long id = tracks.save(new Track(user, "t", key, null, 10)).getId();
            await(() -> tracks.findById(id).orElseThrow().getStatus() == TrackStatus.READY);
        }
        assertThat(clips.findById(clip.getId()).orElseThrow().getStatus()).isEqualTo(TrackStatus.PROCESSING);
        finish.countDown();
        await(() -> clips.findById(clip.getId()).orElseThrow().getStatus() == TrackStatus.READY);
    }

    @Test
    void 종료하면_도구를_끊고_시도_횟수를_쓰지_않은_채_큐에_돌려놓는다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        video.onTranscode = () -> {
            try (var run = tools.start(List.of("sleep", "60"))) {
                started.countDown();
                run.process.getInputStream().readAllBytes(); // 실제 처리기처럼 출력이 끝날 때까지 기다린다
                if (run.finish() != 0) throw new MediaToolException("끊김");
            } catch (IOException e) {
                throw new MediaToolException("끊김", e);
            }
        };
        Clip clip = newClip();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long before = System.nanoTime();
        worker.shutdown();

        assertThat(Duration.ofNanos(System.nanoTime() - before)).isLessThan(Duration.ofSeconds(5));
        assertThat(jdbc.queryForMap("select status, attempts, processing_started_at from clips where id = ?", clip.getId()))
                .containsEntry("STATUS", "PROCESSING").containsEntry("ATTEMPTS", 0).containsEntry("PROCESSING_STARTED_AT", null);
    }

    @Test
    void 처리할_때마다_서버가_죽은_파일은_실패로_둔다() throws Exception {
        // 세 번 잡았고 매번 서버가 죽어 선점만 남은 행. 워커가 먼저 집지 못하게 한 트랜잭션으로 넣는다.
        // 시각은 운영 코드와 같은 매핑(Hibernate)으로 넣는다. JDBC로 java.sql.Timestamp를 넣으면 PostgreSQL에서 시간대만큼 어긋난다.
        Instant old = Instant.now().minus(Duration.ofHours(1));
        Long id = tx.execute(status -> {
            Clip clip = clips.save(new Clip(user, null, "c", "clips/video/x.mov", 10));
            em.flush();
            em.createQuery("update Clip c set c.attempts = 3, c.processingStartedAt = :old where c.id = :id")
                    .setParameter("old", old).setParameter("id", clip.getId()).executeUpdate();
            return clip.getId();
        });
        await(() -> clips.findById(id).orElseThrow().getStatus() == TrackStatus.FAILED);
        assertThat(clips.findById(id).orElseThrow().getFailureReason()).isEqualTo(ProcessingJobs.FAILED);
    }
}
