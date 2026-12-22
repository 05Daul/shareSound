package com.sharesound.clip;

import com.sharesound.track.Track;
import com.sharesound.track.TrackStatus;
import com.sharesound.user.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "clips")
public class Clip {
    public static final int MAX_DURATION_SEC = 60;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    /** 부른 곡. 비어 있을 수 있다. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "track_id")
    private Track track;

    @Column(length = 300)
    private String caption;

    @Column(name = "video_key", nullable = false)
    private String videoKey;

    /** 서버가 처리를 끝내야 생긴다. */
    @Column(name = "thumb_key")
    private String thumbKey;

    @Column(name = "duration_sec", nullable = false)
    private int durationSec;

    @Column(nullable = false)
    private long views;

    /** 트랙과 같은 처리 상태를 쓴다. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private TrackStatus status = TrackStatus.PROCESSING;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "processing_started_at")
    private Instant processingStartedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** 지운 시각. 비어 있으면 살아 있다. 행과 파일은 남지만 어느 API에도 나오지 않는다. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Clip() {}

    /** 새 클립은 PROCESSING으로 시작한다. 썸네일과 변환본은 워커가 채운다. */
    public Clip(User user, Track track, String caption, String videoKey, int durationSec) {
        if (durationSec > MAX_DURATION_SEC) {
            throw new IllegalArgumentException("클립은 " + MAX_DURATION_SEC + "초를 넘길 수 없습니다.");
        }
        this.user = user;
        this.track = track;
        this.caption = caption;
        this.videoKey = videoKey;
        this.durationSec = durationSec;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Track getTrack() { return track; }
    public String getCaption() { return caption; }
    public String getVideoKey() { return videoKey; }
    public String getThumbKey() { return thumbKey; }
    public int getDurationSec() { return durationSec; }
    public long getViews() { return views; }
    public TrackStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeletedAt() { return deletedAt; }
}
