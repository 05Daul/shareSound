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

/**
 * 지운 트랙(deleted_at이 있는 행)은 모든 조회에서 거른다. 전역 필터 대신 조회마다 조건을 적고,
 * SoftDeleteQueryTest가 조건을 빠뜨린 조회를 잡는다. 거르지 않는 조회는 그 테스트에 이유가 있다.
 */
public interface TrackRepository extends JpaRepository<Track, Long>, ProcessingQueue {
    @EntityGraph(attributePaths = "user")
    Page<Track> findByStatusAndDeletedAtIsNull(TrackStatus status, Pageable pageable);

    long countByUserIdAndStatusAndDeletedAtIsNull(Long userId, TrackStatus status);

    @EntityGraph(attributePaths = "user")
    Page<Track> findByUserIdAndStatusAndDeletedAtIsNull(Long userId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<Track> findByUserIdAndDeletedAtIsNull(Long userId, Pageable pageable);

    /** 살아 있는 트랙만. 물려받은 findById는 지운 행도 읽으므로 다시 선언한다. */
    @Override
    @Query("select t from Track t join fetch t.user where t.id = :id and t.deletedAt is null")
    Optional<Track> findById(@Param("id") Long id);

    @Override
    @Query("select count(t) > 0 from Track t where t.id = :id and t.deletedAt is null")
    boolean existsById(@Param("id") Long id);

    /** 지운 행도 읽는다. 워커가 선점한 행을 끝까지 처리할 때만 쓴다. */
    @Query("select t from Track t join fetch t.user where t.id = :id")
    Optional<Track> findAnyById(@Param("id") Long id);

    /** DB에서 한 번에 올려 동시 요청에도 값이 어긋나지 않는다. 바뀐 행이 없으면 0. */
    @Modifying
    @Transactional
    @Query("update Track t set t.plays = t.plays + 1 "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.READY and t.deletedAt is null")
    int incrementPlays(@Param("id") Long id);

    /** 이미 지웠으면 0. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Track t set t.deletedAt = :at where t.id = :id and t.deletedAt is null")
    int softDelete(@Param("id") Long id, @Param("at") Instant at);

    /** 계정을 지울 때. 전에 따로 지운 트랙은 제 시각을 지킨다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Track t set t.deletedAt = :at where t.user.id = :userId and t.deletedAt is null")
    int softDeleteByUser(@Param("userId") Long userId, @Param("at") Instant at);

    // ---- 처리 워커용(ProcessingQueue) ----

    @Override
    @Query("select t.id from Track t where t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts < :maxAttempts "
            + "and t.deletedAt is null and (t.processingStartedAt is null or t.processingStartedAt < :staleBefore) order by t.id")
    List<Long> findProcessable(@Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts, Pageable pageable);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Track t set t.processingStartedAt = :now, t.attempts = t.attempts + 1 "
            + "where t.id = :id and t.status = com.sharesound.track.TrackStatus.PROCESSING and t.attempts < :maxAttempts "
            + "and t.deletedAt is null and (t.processingStartedAt is null or t.processingStartedAt < :staleBefore)")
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
