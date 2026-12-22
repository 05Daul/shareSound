package com.sharesound.auth;

import com.sharesound.common.ApiException;
import org.springframework.http.HttpStatus;

/** 인증 실패. 401로 응답한다. */
public class AuthException extends ApiException {
    public AuthException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
