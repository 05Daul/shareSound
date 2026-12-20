package com.sharesound.clip;

import com.sharesound.track.TrackStatus;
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

public interface ClipRepository extends JpaRepository<Clip, Long> {
    List<Clip> findAllByOrderByCreatedAtDesc();

    @Override
    @EntityGraph(attributePaths = {"user", "track"})
    Optional<Clip> findById(Long id);

    // 사용자와 곡 필터를 둘 다 받을 수 있어 조합마다 메서드를 둔다. 널 파라미터 조건은 DB마다 동작이 달라 피한다.
    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByStatus(TrackStatus status, Pageable pageable);

    long countByUserIdAndStatus(Long userId, TrackStatus status);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByUserIdAndStatus(Long userId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByTrackIdAndStatus(Long trackId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByUserIdAndTrackIdAndStatus(Long userId, Long trackId, TrackStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "track"})
    Page<Clip> findByUserId(Long userId, Pageable pageable);

    /** 곡을 지울 때 이 곡을 가리키던 클립은 남기고 연결만 끊는다. */
    @Modifying
    @Query("update Clip c set c.track = null where c.track.id = :trackId")
    void detachTrack(@Param("trackId") Long trackId);

    @Modifying
    @Transactional
    @Query("update Clip c set c.views = c.views + 1 where c.id = :id and c.status = com.sharesound.track.TrackStatus.READY")
    int incrementViews(@Param("id") Long id);

    // ---- 처리 워커용. 트랙과 같은 규칙의 조건부 갱신이라 여러 번 실행하거나 동시에 실행해도 안전하다. ----

    @Query("select c.id from Clip c where c.status = com.sharesound.track.TrackStatus.PROCESSING "
            + "and (c.processingStartedAt is null or c.processingStartedAt < :staleBefore) order by c.id")
    List<Long> findProcessable(@Param("staleBefore") Instant staleBefore, Pageable pageable);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.processingStartedAt = :now, c.attempts = c.attempts + 1 "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING "
            + "and (c.processingStartedAt is null or c.processingStartedAt < :staleBefore)")
    int claim(@Param("id") Long id, @Param("now") Instant now, @Param("staleBefore") Instant staleBefore);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.status = com.sharesound.track.TrackStatus.READY, c.videoKey = :videoKey, "
            + "c.thumbKey = :thumbKey, c.processingStartedAt = null, c.failureReason = null "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int complete(@Param("id") Long id, @Param("videoKey") String videoKey, @Param("thumbKey") String thumbKey);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.status = com.sharesound.track.TrackStatus.FAILED, c.processingStartedAt = null, "
            + "c.failureReason = :reason where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int fail(@Param("id") Long id, @Param("reason") String reason);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update Clip c set c.processingStartedAt = null, c.failureReason = :reason "
            + "where c.id = :id and c.status = com.sharesound.track.TrackStatus.PROCESSING")
    int release(@Param("id") Long id, @Param("reason") String reason);
}
