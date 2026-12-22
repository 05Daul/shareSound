package com.sharesound.common;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 컨트롤러에 닿기 전(보안 필터, 서블릿 컨테이너)에 난 오류의 본문도 {@link ErrorResponse}로 맞춘다. */
@Hidden
@RestController
public class ErrorPageController implements ErrorController {

    @RequestMapping("/error")
    ResponseEntity<ErrorResponse> error(HttpServletRequest request) {
        // 오류 없이 주소로 직접 부르면 상태가 없다. 없는 주소로 답한다.
        int status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code ? code : 404;
        return ResponseEntity.status(status).body(new ErrorResponse(ApiExceptionHandler.messageFor(status)));
    }
}
