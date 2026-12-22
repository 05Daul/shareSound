package com.sharesound.track;

import com.sharesound.media.ProcessingQueue;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TrackRepository extends JpaRepository<Track, Long>, ProcessingQueue {
    List<Track> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "user")
    Page<Track> findByStatus(TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    long countByUserIdAndStatus(Long userId, TrackStatus status);

    Page<Track> findByUserIdAndStatus(Long userId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<Track> findByUserId(Long userId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "user")
    Optional<Track> findById(Long id);

    /** DB에서 한 번에 올려 동시 요청에도 값이 어긋나지 않는다. 바뀐 행이 없으면 0. */
    @Modifying
    @Transactional
    @Query("update Track t set t.plays = t.plays + 1 "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.READY")
    int incrementPlays(@Param("id") Long id);

    // ---- 처리 워커용(ProcessingQueue) ----

    @Override
    @Query("select t.id from Track t where t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts < :maxAttempts "
            + "and (t.processingStartedAt is null or t.processingStartedAt < :staleBefore) order by t.id")
    List<Long> findProcessable(@Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts, Pageable pageable);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.processingStartedAt = :now, t.attempts = t.attempts + 1 "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts < :maxAttempts "
            + "and (t.processingStartedAt is null or t.processingStartedAt < :staleBefore)")
    int claim(@Param("id") Long id, @Param("now") Instant now, @Param("staleBefore") Instant staleBefore,
              @Param("maxAttempts") int maxAttempts);

    @Override
    @Query("select coalesce(max(t.attempts), 0) from Track t where t.id = :id")
    int attemptsOf(@Param("id") Long id);

    /** 아직 PROCESSING인 행만 완료로 바꾼다. 처리 중에 삭제됐으면 0을 돌려준다. */
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.status = com.sharesound.track.TrackStatus.READY, t.audioKey = :audioKey, "
            + "t.waveform = :waveform, t.processingStartedAt = null, t.failureReason = null "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING")
    int complete(@Param("id") Long id, @Param("audioKey") String audioKey, @Param("waveform") String waveform);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.status = com.sharesound.track.TrackStatus.FAILED, t.processingStartedAt = null, "
            + "t.failureReason = :reason where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING")
    int fail(@Param("id") Long id, @Param("reason") String reason);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.processingStartedAt = null, t.failureReason = :reason "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING")
    int release(@Param("id") Long id, @Param("reason") String reason);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.processingStartedAt = null, t.attempts = t.attempts - 1 "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts > 0")
    int requeue(@Param("id") Long id);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.status = com.sharesound.track.TrackStatus.FAILED, t.processingStartedAt = null, "
            + "t.failureReason = :reason where t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts >= :maxAttempts "
            + "and (t.processingStartedAt is null or t.processingStartedAt < :staleBefore)")
    int failExhausted(@Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts, @Param("reason") String reason);
}
