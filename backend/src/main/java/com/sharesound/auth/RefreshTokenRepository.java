package com.sharesound.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** 잠그기 전에 누구의 토큰인지만 읽는다. 엔티티를 읽으면 잠근 뒤에도 옛 값이 남는다. */
    @Query("select t.user.id from RefreshToken t where t.tokenHash = :hash")
    Optional<Long> findUserIdByTokenHash(@Param("hash") String hash);

    /** 묶음에서 지금 쓰는 토큰을 교체된 것으로 바꾼다. */
    @Modifying(clearAutomatically = true)
    @Query("update RefreshToken t set t.usedAt = :now where t.family = :family and t.usedAt is null")
    void retireLive(@Param("family") String family, @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("update RefreshToken t set t.revoked = true where t.family = :family")
    void revokeFamily(@Param("family") String family);

    /** 계정을 지울 때 모든 기기의 로그인을 끊는다. */
    @Modifying(clearAutomatically = true)
    @Query("update RefreshToken t set t.revoked = true where t.user.id = :userId")
    int revokeAllOfUser(@Param("userId") Long userId);

    @Query("select count(t) from RefreshToken t where t.family = :family and t.usedAt is null and t.revoked = false")
    long countLive(@Param("family") String family);

    @Modifying(clearAutomatically = true)
    @Query("delete from RefreshToken t where t.revoked = true or t.expiresAt <= :now")
    void deleteDead(@Param("now") Instant now);
}
