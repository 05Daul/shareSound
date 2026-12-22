package com.sharesound.clip;

import com.sharesound.track.TrackStatus;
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
 * 지운 클립(deleted_at이 있는 행)은 모든 조회에서 거른다. 전역 필터 대신 조회마다 조건을 적고,
 * SoftDeleteQueryTest가 조건을 빠뜨린 조회를 잡는다. 거르지 않는 조회는 그 테스트에 이유가 있다.
 * 부른 곡(track)은 지워져도 연결을 남기고 응답에서만 비운다(ClipResponse). 그래서 곡으로 거르는 목록은 곡도 살아 있어야 한다.
 */
public interface ClipRepository extends JpaRepository<Clip, Long>, ProcessingQueue {
    /** 살아 있는 클립만. 물려받은 findById는 지운 행도 읽으므로 다시 선언한다. */
    @Override
    @Query("select c from Clip c join fetch c.user left join fetch c.track where c.id = :id and c.deletedAt is null")
    Optional<Clip> findById(@Param("id") Long id);

    @Override
    @Query("select count(c) > 0 from Clip c where c.id = :id and c.deletedAt is null")
    boolean existsById(@Param("id") Long id);

    /** 지운 행도 읽는다. 워커가 선점한 행을 끝까지 처리할 때만 쓴다. */
    @Query("select c from Clip c join fetch c.user left join fetch c.track where c.id = :id")
    Optional<Clip> findAnyById(@Param("id") Long id);

    // 사용자와 곡 필터를 둘 다 받을 수 있어 조합마다 메서드를 둔다. 널 파라미터 조건은 DB마다 동작이 달라 피한다.
    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByStatusAndDeletedAtIsNull(TrackStatus status, Pageable pageable);

    long countByUserIdAndStatusAndDeletedAtIsNull(Long userId, TrackStatus status);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByUserIdAndStatusAndDeletedAtIsNull(Long userId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    @Query(value = "select c from Clip c join c.track t where t.id = :trackId and t.deletedAt is null "
            + "and c.status = :status and c.deletedAt is null",
            countQuery = "select count(c) from Clip c join c.track t where t.id = :trackId and t.deletedAt is null "
                    + "and c.status = :status and c.deletedAt is null")
    Page<Clip> findByLiveTrack(@Param("trackId") Long trackId, @Param("status") TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    @Query(value = "select c from Clip c join c.track t where c.user.id = :userId and t.id = :trackId and t.deletedAt is null "
            + "and c.status = :status and c.deletedAt is null",
            countQuery = "select count(c) from Clip c join c.track t where c.user.id = :userId and t.id = :trackId "
                    + "and t.deletedAt is null and c.status = :status and c.deletedAt is null")
    Page<Clip> findByUserAndLiveTrack(@Param("userId") Long userId, @Param("trackId") Long trackId,
                                      @Param("status") TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByUserIdAndDeletedAtIsNull(Long userId, Pageable pageable);

    @Modifying
    @Transactional
    @Query("update Clip c set c.views = c.views + 1 where c.id = :id and c.status = com.sharesound.track.TrackStatus.READY "
            + "and c.deletedAt is null")
    int incrementViews(@Param("id") Long id);

    /** 이미 지웠으면 0. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Clip c set c.deletedAt = :at where c.id = :id and c.deletedAt is null")
    int softDelete(@Param("id") Long id, @Param("at") Instant at);

    /** 계정을 지울 때. 전에 따로 지운 클립은 제 시각을 지킨다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Clip c set c.deletedAt = :at where c.user.id = :userId and c.deletedAt is null")
    int softDeleteByUser(@Param("userId") Long userId, @Param("at") Instant at);

    // ---- 처리 워커용(ProcessingQueue) ----

    @Override
    @Query("select c.id from Clip c where c.status = com.sharesound.track.TrackStatus.PROCESSING and c.attempts < :maxAttempts "
            + "and c.deletedAt is null and (c.processingStartedAt is null or c.processingStartedAt < :staleBefore) order by c.id")
    List<Long> findProcessable(@Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts, Pageable pageable);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.processingStartedAt = :now, c.attempts = c.attempts + 1 "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING and c.attempts < :maxAttempts "
            + "and c.deletedAt is null and (c.processingStartedAt is null or c.processingStartedAt < :staleBefore)")
    int claim(@Param("id") Long id, @Param("now") Instant now, @Param("staleBefore") Instant staleBefore,
              @Param("maxAttempts") int maxAttempts);

    @Override
    @Query("select coalesce(max(c.attempts), 0) from Clip c where c.id = :id")
    int attemptsOf(@Param("id") Long id);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.status = com.sharesound.track.TrackStatus.READY, c.videoKey = :videoKey, "
            + "c.thumbKey = :thumbKey, c.processingStartedAt = null, c.failureReason = null "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int complete(@Param("id") Long id, @Param("videoKey") String videoKey, @Param("thumbKey") String thumbKey);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.status = com.sharesound.track.TrackStatus.FAILED, c.processingStartedAt = null, "
            + "c.failureReason = :reason where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int fail(@Param("id") Long id, @Param("reason") String reason);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.processingStartedAt = null, c.failureReason = :reason "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int release(@Param("id") Long id, @Param("reason") String reason);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.processingStartedAt = null, c.attempts = c.attempts - 1 "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING and c.attempts > 0")
    int requeue(@Param("id") Long id);

    @Override
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.status = com.sharesound.track.TrackStatus.FAILED, c.processingStartedAt = null, "
            + "c.failureReason = :reason where c.status = com.sharesound.track.TrackStatus.PROCESSING and c.attempts >= :maxAttempts "
            + "and (c.processingStartedAt is null or c.processingStartedAt < :staleBefore)")
    int failExhausted(@Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts, @Param("reason") String reason);
}
