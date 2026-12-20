package com.sharesound.common;

import com.sharesound.auth.AuthException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(AuthException.class)
    ResponseEntity<ErrorResponse> auth(AuthException e) {
        return body(HttpStatus.UNAUTHORIZED, e.getMessage());
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> api(ApiException e) {
        return body(e.status(), e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorResponse> tooLarge(MaxUploadSizeExceededException e) {
        return body(HttpStatus.CONTENT_TOO_LARGE, "파일이 너무 큽니다.");
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class})
    ResponseEntity<ErrorResponse> badRequest(Exception e) {
        String message = e instanceof IllegalArgumentException ? e.getMessage() : "요청 값이 올바르지 않습니다.";
        return body(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseEntity<ErrorResponse> body(HttpStatus status, String message) {
        // 메시지 없는 예외(new IllegalArgumentException() 등)도 본문의 message는 비지 않게 한다.
        return ResponseEntity.status(status).body(new ErrorResponse(message == null ? "요청을 처리할 수 없습니다." : message));
    }
}
