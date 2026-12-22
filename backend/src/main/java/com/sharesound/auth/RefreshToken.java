package com.sharesound.auth;

import com.sharesound.user.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, length = 36)
    private String family;

    /** 새 토큰으로 교체된 시각. 비어 있으면 지금 쓰는 토큰이다. */
    @Column(name = "used_at")
    private Instant usedAt;

    @Column(nullable = false)
    private boolean revoked;

    protected RefreshToken() {}

    public RefreshToken(User user, String family, String tokenHash, Instant expiresAt) {
        this.user = user;
        this.family = family;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public User getUser() { return user; }
    public boolean isRevoked() { return revoked; }
    public boolean isExpired(Instant now) { return !expiresAt.isAfter(now); }
    public String getFamily() { return family; }
    public Instant getUsedAt() { return usedAt; }
}
