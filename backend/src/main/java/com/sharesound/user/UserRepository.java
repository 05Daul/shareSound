package com.sharesound.user;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** 지운 사용자(deleted_at이 있는 행)는 모든 조회에서 거른다(SoftDeleteQueryTest). */
public interface UserRepository extends JpaRepository<User, Long> {
    @Override
    @Query("select u from User u where u.id = :id and u.deletedAt is null")
    Optional<User> findById(@Param("id") Long id);

    @Override
    @Query("select count(u) > 0 from User u where u.id = :id and u.deletedAt is null")
    boolean existsById(@Param("id") Long id);

    /**
     * 살아 있는 사용자 행을 잠근다. 같은 사용자의 토큰 갱신, 업로드 저장, 계정 삭제를 한 줄로 세운다.
     * 기다리는 사이에 계정이 지워졌으면 비어 있다(PostgreSQL은 잠근 뒤 바뀐 행으로 조건을 다시 본다).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id and u.deletedAt is null")
    Optional<User> lockLiveById(@Param("id") Long id);

    // 이름과 사진은 따로 바뀌므로 필요한 열만 갱신한다. 엔티티를 통째로 저장하면 동시에 바뀐 다른 열을 덮어쓴다.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.name = :name where u.id = :id and u.deletedAt is null")
    int rename(@Param("id") Long id, @Param("name") String name);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.avatarKey = :key where u.id = :id and u.deletedAt is null")
    int setAvatarKey(@Param("id") Long id, @Param("key") String key);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.deletedAt = :at where u.id = :id and u.deletedAt is null")
    int softDelete(@Param("id") Long id, @Param("at") Instant at);
}
