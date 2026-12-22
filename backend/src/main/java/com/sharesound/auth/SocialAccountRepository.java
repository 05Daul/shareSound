package com.sharesound.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {
    /** 살아 있는 연결만. 지운 계정의 옛 연결(active = NULL)은 로그인에 쓰지 않는다. */
    Optional<SocialAccount> findByProviderAndProviderUserIdAndActiveTrue(String provider, String providerUserId);

    /** 계정을 지울 때 연결을 끊는다. 행은 남기고, 같은 소셜 계정이 새 계정을 만들 수 있게 active를 비운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SocialAccount s set s.active = null where s.user.id = :userId")
    int deactivateByUserId(@Param("userId") Long userId);
}
