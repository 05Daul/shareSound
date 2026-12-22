package com.sharesound.clip;

import static org.assertj.core.api.Assertions.assertThat;

import com.sharesound.clip.processing.ClipProcessor;
import com.sharesound.media.ProcessingJobs;
import com.sharesound.storage.FileStorage;
import com.sharesound.track.TrackStatus;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import com.sharesound.worker.ProcessingWorker;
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

/** 클립 처리 상태 전이를 가짜 영상 처리기로 시험한다. TrackProcessingTest와 같은 규칙이다. */
@SpringBootTest
@Import(FakeVideoConfig.class)
class ClipProcessingTest {
    @Autowired ClipRepository clips;
    @Autowired UserRepository users;
    @Autowired FileStorage storage;
    @Autowired ClipProcessor processor;
    @Autowired ProcessingWorker worker;
    @Autowired FakeVideoProcessor fake;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;

    private User user;

    @BeforeEach
    void setUp() {
        fake.reset();
        user = users.save(new User("clip-worker-" + UUID.randomUUID()));
    }

    private Clip newClip() throws IOException {
        String key = "clips/video/" + UUID.randomUUID() + ".mov";
        storage.put(key, new ByteArrayInputStream("source".getBytes()));
        return clips.save(new Clip(user, null, "c", key, 10));
    }

    private Clip reload(Clip c) {
        return clips.findById(c.getId()).orElseThrow();
    }

    @Test
    void 처리가_끝나면_변환본과_썸네일이_생기고_원본은_지워진다() throws Exception {
        Clip c = newClip();
        String sourceKey = c.getVideoKey();

        processor.process(c.getId());

        Clip done = reload(c);
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getVideoKey()).isEqualTo("clips/video/derived/" + c.getId() + ".mp4");
        assertThat(done.getThumbKey()).isEqualTo("clips/thumb/" + c.getId() + ".jpg");
        assertThat(storage.load(done.getVideoKey()).exists()).isTrue();
        assertThat(storage.load(done.getThumbKey()).exists()).isTrue();
        assertThat(storage.load(sourceKey).exists()).isFalse();
    }

    @Test
    void 한_번_실패하면_선점이_풀리고_다시_시도해서_성공한다() throws Exception {
        Clip c = newClip();
        fake.failures = 1;

        processor.process(c.getId());
        Clip afterFail = reload(c);
        assertThat(afterFail.getStatus()).isEqualTo(TrackStatus.PROCESSING);
        assertThat(afterFail.getAttempts()).isEqualTo(1);
        assertThat(afterFail.getFailureReason()).isEqualTo(ProcessingJobs.FAILED);

        processor.process(c.getId());
        Clip done = reload(c);
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getAttempts()).isEqualTo(2);
        assertThat(done.getFailureReason()).isNull();
    }

    @Test
    void 세_번_실패하면_FAILED이고_원본은_남고_결과_파일은_없다() throws Exception {
        Clip c = newClip();
        fake.failures = 99;

        for (int i = 0; i < 4; i++) processor.process(c.getId()); // 네 번째는 이미 FAILED라 아무 일도 하지 않는다

        Clip failed = reload(c);
        assertThat(failed.getStatus()).isEqualTo(TrackStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(3);
        assertThat(failed.getFailureReason()).isNotBlank();
        assertThat(storage.load(failed.getVideoKey()).exists()).isTrue();
        assertThat(storage.load("clips/video/derived/" + c.getId() + ".mp4").exists()).isFalse();
        assertThat(storage.load("clips/thumb/" + c.getId() + ".jpg").exists()).isFalse();
    }

    /**
     * 선점 시각을 운영 코드와 같은 매핑(Hibernate)으로 넣는다. JDBC로 java.sql.Timestamp를 넣으면 JVM 시간대의 벽시계가
     * 들어가는데, Hibernate는 PostgreSQL의 TIMESTAMP에 UTC 벽시계로 쓰고 읽는다. 한국 시간대에서는 9시간 어긋나
     * PostgreSQL에서만 실패했다(H2는 두 방식이 같은 값을 넣는다).
     */
    private void startedAt(Clip c, Instant at) {
        tx.executeWithoutResult(status -> em.createQuery("update Clip x set x.processingStartedAt = :at where x.id = :id")
                .setParameter("at", at).setParameter("id", c.getId()).executeUpdate());
    }

    @Test
    void 방금_누가_잡은_클립은_건드리지_않고_오래된_선점은_다시_집는다() throws Exception {
        Clip c = newClip();
        startedAt(c, Instant.now().minusSeconds(60));
        processor.process(c.getId());
        assertThat(reload(c).getStatus()).isEqualTo(TrackStatus.PROCESSING);
        assertThat(reload(c).getAttempts()).isZero();

        startedAt(c, Instant.now().minusSeconds(3600));
        processor.process(c.getId());
        assertThat(reload(c).getStatus()).isEqualTo(TrackStatus.READY);
    }

    @Test
    void 같은_클립은_한_번만_선점된다() throws Exception {
        Clip c = newClip();
        Instant now = Instant.now();
        assertThat(clips.claim(c.getId(), now, now.minusSeconds(1800), 3)).isEqualTo(1);
        assertThat(clips.claim(c.getId(), now, now.minusSeconds(1800), 3)).isZero();
    }

    @Test
    void 이미_끝난_클립을_다시_처리해도_아무_일도_없다() throws Exception {
        Clip c = newClip();
        processor.process(c.getId());
        int attempts = reload(c).getAttempts();
        processor.process(c.getId());
        assertThat(reload(c).getAttempts()).isEqualTo(attempts);
    }

    @Test
    void 변환하는_사이에_지워지면_끝까지_처리하고_결과_파일을_남긴다() throws Exception {
        Clip c = newClip();
        fake.onTranscode = () -> jdbc.update("update clips set deleted_at = current_timestamp where id = ?", c.getId());

        processor.process(c.getId());

        assertThat(clips.findById(c.getId())).as("지운 클립은 보이지 않는다").isEmpty();
        Clip done = clips.findAnyById(c.getId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(done.getDeletedAt()).isNotNull();
        assertThat(storage.load(done.getVideoKey()).exists()).isTrue();
        assertThat(storage.load(done.getThumbKey()).exists()).isTrue();
    }

    @Test
    void 지운_클립은_워커가_집지_않는다() throws Exception {
        jdbc.update("update clips set status = 'FAILED' where status = 'PROCESSING'");
        Clip c = newClip();
        jdbc.update("update clips set deleted_at = current_timestamp where id = ?", c.getId());

        assertThat(worker.runClipsOnce()).isZero();
        assertThat(storage.load(c.getVideoKey()).exists()).isTrue();
        jdbc.update("update clips set deleted_at = null where id = ?", c.getId());
        assertThat(worker.runClipsOnce()).as("되살리면 다시 집는다").isEqualTo(1);
    }

    @Test
    void 워커는_클립을_동시_처리_수만큼_집는다() throws Exception {
        jdbc.update("update clips set status = 'FAILED' where status = 'PROCESSING'");
        Clip a = newClip();
        Clip b = newClip();

        assertThat(worker.runClipsOnce()).isEqualTo(1); // clip-concurrency 기본값 1
        assertThat(worker.runClipsOnce()).isEqualTo(1);
        assertThat(worker.runClipsOnce()).isZero();
        assertThat(reload(a).getStatus()).isEqualTo(TrackStatus.READY);
        assertThat(reload(b).getStatus()).isEqualTo(TrackStatus.READY);
    }
}
