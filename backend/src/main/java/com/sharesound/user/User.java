package com.sharesound.user;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    public static final int NAME_MAX = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = NAME_MAX)
    private String name;

    @Column
    private String email;

    @Column(name = "avatar_key")
    private String avatarKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** 지운 시각. 비어 있으면 살아 있다. 지운 사용자는 어느 API에도 나오지 않는다. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected User() {}

    public User(String name) {
        this.name = name;
    }

    public User(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getAvatarKey() { return avatarKey; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeletedAt() { return deletedAt; }
}
