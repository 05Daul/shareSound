package com.sharesound.auth;

import com.sharesound.user.User;
import jakarta.persistence.*;

@Entity
@Table(name = "social_accounts")
public class SocialAccount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 20)
    private String provider;

    @Column(name = "provider_user_id", nullable = false, length = 100)
    private String providerUserId;

    /** 살아 있는 연결은 TRUE, 계정을 지워 끊긴 연결은 NULL이다. 유일 제약이 살아 있는 연결에만 걸리게 하려는 값이다(V7). */
    @Column
    private Boolean active = Boolean.TRUE;

    protected SocialAccount() {}

    public SocialAccount(User user, String provider, String providerUserId) {
        this.user = user;
        this.provider = provider;
        this.providerUserId = providerUserId;
    }

    public User getUser() { return user; }
}
