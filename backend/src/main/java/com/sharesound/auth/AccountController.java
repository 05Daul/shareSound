package com.sharesound.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 계정 삭제. 프로필(UserController)과 같은 주소지만, 토큰과 소셜 연결을 다루므로 auth에 둔다. */
@RestController
public class AccountController {
    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    /** 유예 기간 없이 바로 지운다. 사용자가 되돌릴 방법은 없다. 지운 뒤에는 이 토큰도 401이다. */
    @DeleteMapping("/api/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt) {
        accounts.delete(Long.valueOf(jwt.getSubject()));
    }
}
