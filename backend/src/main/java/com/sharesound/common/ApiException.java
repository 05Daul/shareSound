package com.sharesound.common;

import org.springframework.http.HttpStatus;

/** 상태 코드를 가진 요청 오류. 본문은 {"message": ...}로 응답한다. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, message);
    }

    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    /** 토큰은 유효했지만 그 사이에 계정이 지워졌다. 지운 사용자의 토큰은 보통 JWT 검사(LiveUserValidator)에서 먼저 401이 된다. */
    public static ApiException accountGone() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
    }

    public static ApiException tooLarge(String message) {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, message);
    }
}
