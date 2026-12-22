package com.sharesound.auth;

import com.sharesound.common.ApiException;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

/** 소셜 제공자 하나의 토큰 검증기. 새 제공자는 구현 클래스 하나로 추가한다. */
public interface SocialVerifier {
    String provider();

    /**
     * 제공자 서버를 부르므로 느릴 수 있다. DB 트랜잭션 밖에서 부른다.
     * 토큰이 올바르지 않으면 {@link AuthException}(401), 제공자에 닿지 못하면 503이다.
     */
    SocialProfile verify(String token);

    static ApiException unavailable(String name, Exception cause) {
        LoggerFactory.getLogger(SocialVerifier.class).warn("{} 로그인 서버에 닿지 못했습니다.", name, cause);
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, name + " 로그인을 지금 쓸 수 없습니다. 잠시 후 다시 시도하세요.");
    }
}
