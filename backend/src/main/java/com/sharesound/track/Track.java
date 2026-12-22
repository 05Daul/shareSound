package com.sharesound.track;

import com.sharesound.user.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "tracks")
public class Track {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(name = "audio_key", nullable = false)
    private String audioKey;

    @Column(name = "cover_key")
    private String coverKey;

    @Column(name = "duration_sec", nullable = false)
    private int durationSec;

    /** 파형 막대 높이를 JSON 숫자 배열 문자열로 저장한다. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String waveform;

    @Column(nullable = false)
    private long plays;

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

    protected Track() {}

    /** 새 트랙은 PROCESSING으로 시작한다. 파형은 워커가 채운다. */
    public Track(User user, String title, String audioKey, String coverKey, int durationSec) {
        this.user = user;
        this.title = title;
        this.audioKey = audioKey;
        this.coverKey = coverKey;
        this.durationSec = durationSec;
        this.waveform = "[]";
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getTitle() { return title; }
    public String getAudioKey() { return audioKey; }
    public String getCoverKey() { return coverKey; }
    public int getDurationSec() { return durationSec; }
    public String getWaveform() { return waveform; }
    public long getPlays() { return plays; }
    public TrackStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeletedAt() { return deletedAt; }
}
