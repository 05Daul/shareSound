package com.sharesound.security;

import com.sharesound.user.UserRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 액세스 토큰의 사용자가 살아 있는지 본다. 지운 계정의 토큰은 만료(최대 15분) 전에도 잘못된 토큰으로 보고 401이다.
 * 읽기, 쓰기, 토큰이 붙은 공개 경로 모두 같다(다른 잘못된 토큰과 같은 규칙). 토큰이 붙은 요청마다 기본 키 조회가 한 번 는다.
 * 검사와 요청 처리 사이에 지워지는 경우는 각 쓰기가 사용자 행을 다시 확인해 막는다.
 */
class LiveUserValidator implements OAuth2TokenValidator<Jwt> {
    private static final OAuth2Error GONE = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "사용자를 찾을 수 없습니다.", null);

    private final UserRepository users;

    LiveUserValidator(UserRepository users) {
        this.users = users;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        Long id;
        try {
            id = Long.valueOf(token.getSubject());
        } catch (NumberFormatException e) {
            return OAuth2TokenValidatorResult.failure(GONE);
        }
        return users.existsById(id) ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(GONE);
    }
}
