package com.sharesound.common;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * 컨트롤러에서 나온 모든 예외를 {@link ErrorResponse}로 바꾼다. 사용자에게 보일 문구는 {@link ApiException}으로만 낸다.
 * Spring이 만드는 오류(잘못된 JSON, 404, 405, 415 등)는 부모 클래스가 상태와 헤더를 정하고 본문만 여기서 맞춘다.
 * 그 밖의 예외는 버그나 장애다. 로그에 남기고 500으로 답하며 내부 메시지는 내보내지 않는다.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private static final Map<Integer, String> MESSAGES = Map.of(
            400, "요청 값이 올바르지 않습니다.",
            401, "로그인이 필요합니다.",
            403, "권한이 없습니다.",
            404, "찾을 수 없습니다.",
            405, "지원하지 않는 요청 방식입니다.",
            406, "지원하지 않는 응답 형식입니다.",
            413, "파일이 너무 큽니다.",
            415, "지원하지 않는 요청 형식입니다.");

    /** 예외에 사용자용 문구가 없을 때 상태 코드로 정하는 문구. */
    static String messageFor(int status) {
        String message = MESSAGES.get(status);
        if (message != null) return message;
        return status >= 500 ? "서버에 문제가 생겼습니다. 잠시 후 다시 시도하세요." : "요청을 처리할 수 없습니다.";
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> api(ApiException e) {
        return ResponseEntity.status(e.status()).body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        // 미디어를 받던 재생기가 연결을 끊은 것이다. 흔한 일이고 받을 상대도 없다.
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) return null;
        log.error("처리하지 않은 예외입니다.", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ErrorResponse(messageFor(500)));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) log.error("요청을 처리하지 못했습니다.", e);
        return super.handleExceptionInternal(e, new ErrorResponse(messageFor(status.value())), headers, status, request);
    }
}
