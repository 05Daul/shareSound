package com.sharesound.auth;

/** 인증 실패. 401로 응답한다. */
public class AuthException extends RuntimeException {
    public AuthException(String message) {
        super(message);
    }
}
