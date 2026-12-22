package com.sharesound.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.media.ProcessingJobs;
import com.sharesound.storage.FileStorage;
import com.sharesound.worker.ProcessingWorker;
import com.sharesound.track.processing.TrackProcessor;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 처리 상태 전이를 가짜 오디오 처리기로 시험한다. */
@SpringBootTest
@Import({FakeAudioConfig.class, com.sharesound.user.FakeImageConfig.class})
class TrackProcessingTest {
    @Autowired TrackRepository tracks;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;
    @Autowired TrackProcessor processor;
    @Autowired ProcessingWorker worker;
    @Autowired FakeAudioProcessor fake;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;

    private User user;

    @BeforeEach
    void setUp() {
        fake.reset();
        user = users.save(new User("worker-" + UUID.randomUUID()));
    }

    private Track newTrack(String extension) throws IOException {
        String key = "tracks/audio/" + UUID.randomUUID() + "." + extension;
        storage.put(key, new ByteArrayInputStream("source".getBytes()));
        return tracks.save(new Track(user, "t", key, null, 10));
    }

    private Track reload(Track t) {
        return tracks.findById(t.getId()).orElseThrow();
    }

    @Test
    void 한_번_실패하면_선점이_풀리고_다시_시도해서_성공한다() throws Exception {
        Track t = newTrack("wav");
        fake.failures = 1;

        processor.process(t.getId());
        Track afterFail = reload(t);
        assertThat(afterFail.getStatus()).isEqualTo(TrackStatus.PROCESSING);
        assertThat(afterFail.getAttempts()).isEqualTo(1);
        assertThat(afterFail.getFailureReason()).isEqualTo(ProcessingJobs.FAILED);

        processor.process(t.getId());
        Track done = reload(t);
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getAttempts()).isEqualTo(2);
        assertThat(done.getFailureReason()).isNull();
    }

    @Test
    void 세_번_실패하면_FAILED이고_원본은_남고_결과_파일은_없다() throws Exception {
        Track t = newTrack("wav");
        fake.failures = 99;

        for (int i = 0; i < 4; i++) processor.process(t.getId()); // 네 번째는 이미 FAILED라 아무 일도 하지 않는다

        Track failed = reload(t);
        assertThat(failed.getStatus()).isEqualTo(TrackStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(3);
        assertThat(failed.getFailureReason()).isNotBlank();
        assertThat(storage.load(failed.getAudioKey()).exists()).isTrue();
        assertThat(storage.load("tracks/audio/derived/" + t.getId() + ".m4a").exists()).isFalse();
    }

    /**
     * 선점 시각을 운영 코드와 같은 매핑(Hibernate)으로 넣는다. JDBC로 java.sql.Timestamp를 넣으면 JVM 시간대의 벽시계가
     * 들어가는데, Hibernate는 PostgreSQL의 TIMESTAMP에 UTC 벽시계로 쓰고 읽는다. 한국 시간대에서는 9시간 어긋나
     * PostgreSQL에서만 실패했다(H2는 두 방식이 같은 값을 넣는다).
     */
    private void startedAt(Track t, Instant at) {
        tx.executeWithoutResult(status -> em.createQuery("update Track x set x.processingStartedAt = :at where x.id = :id")
                .setParameter("at", at).setParameter("id", t.getId()).executeUpdate());
    }

    @Test
    void 방금_누가_잡은_트랙은_건드리지_않고_오래된_선점은_다시_집는다() throws Exception {
        Track t = newTrack("mp3");
        startedAt(t, Instant.now().minusSeconds(60));
        processor.process(t.getId());
        assertThat(reload(t).getStatus()).isEqualTo(TrackStatus.PROCESSING);
        assertThat(reload(t).getAttempts()).isZero();

        startedAt(t, Instant.now().minusSeconds(3600));
        processor.process(t.getId());
        assertThat(reload(t).getStatus()).isEqualTo(TrackStatus.READY);
    }

    @Test
    void 같은_트랙은_한_번만_선점된다() throws Exception {
        Track t = newTrack("mp3");
        Instant now = Instant.now();
        assertThat(tracks.claim(t.getId(), now, now.minusSeconds(1800), 3)).isEqualTo(1);
        assertThat(tracks.claim(t.getId(), now, now.minusSeconds(1800), 3)).isZero();
    }

    @Test
    void 이미_끝난_트랙을_다시_처리해도_아무_일도_없다() throws Exception {
        Track t = newTrack("mp3");
        processor.process(t.getId());
        Track done = reload(t);
        processor.process(t.getId());
        assertThat(reload(t).getAttempts()).isEqualTo(done.getAttempts());
    }

    @Test
    void 변환하는_사이에_지워지면_끝까지_처리하고_결과_파일을_남긴다() throws Exception {
        Track t = newTrack("wav");
        fake.onTranscode = () -> jdbc.update("update tracks set deleted_at = current_timestamp where id = ?", t.getId());

        processor.process(t.getId());

        assertThat(tracks.findById(t.getId())).as("지운 트랙은 보이지 않는다").isEmpty();
        Track done = tracks.findAnyById(t.getId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getDeletedAt()).isNotNull();
        assertThat(storage.load(done.getAudioKey()).exists()).as("되살리면 바로 재생된다").isTrue();
    }

    @Test
    void 지운_트랙은_워커가_집지_않는다() throws Exception {
        jdbc.update("update tracks set status = 'FAILED' where status = 'PROCESSING'");
        Track t = newTrack("wav");
        jdbc.update("update tracks set deleted_at = current_timestamp where id = ?", t.getId());

        assertThat(worker.runOnce()).isZero();
        assertThat(tracks.findAnyById(t.getId()).orElseThrow().getAttempts()).isZero();
        assertThat(storage.load(t.getAudioKey()).exists()).isTrue();

        jdbc.update("update tracks set deleted_at = null where id = ?", t.getId());
        assertThat(worker.runOnce()).as("되살리면 다시 집는다").isEqualTo(1);
        assertThat(reload(t).getStatus()).isEqualTo(TrackStatus.READY);
    }

    @Test
    void 워커는_동시에_처리할_수_있는_개수만큼_집는다() throws Exception {
        jdbc.update("update tracks set status = 'FAILED' where status = 'PROCESSING'");
        Track a = newTrack("mp3");
        Track b = newTrack("mp3");
        Track c = newTrack("mp3");

        assertThat(worker.runOnce()).isEqualTo(2);
        assertThat(worker.runOnce()).isEqualTo(1);
        assertThat(worker.runOnce()).isZero();
        for (Track t : new Track[]{a, b, c}) assertThat(reload(t).getStatus()).isEqualTo(TrackStatus.READY);
    }
}
