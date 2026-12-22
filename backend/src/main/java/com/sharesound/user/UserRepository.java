package com.sharesound.user;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, Long> {
    /** 사용자 행을 잠근다. 같은 사용자의 로그인 토큰을 바꾸는 작업을 한 줄로 세울 때 쓴다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(@Param("id") Long id);

    // 이름과 사진은 따로 바뀌므로 필요한 열만 갱신한다. 엔티티를 통째로 저장하면 동시에 바뀐 다른 열을 덮어쓴다.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.name = :name where u.id = :id")
    int rename(@Param("id") Long id, @Param("name") String name);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.avatarKey = :key where u.id = :id")
    int setAvatarKey(@Param("id") Long id, @Param("key") String key);
}
