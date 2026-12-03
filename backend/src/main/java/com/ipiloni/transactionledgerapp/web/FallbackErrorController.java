package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * Replaces Spring Boot's default /error endpoint so that failures raised outside Spring MVC
 * (e.g. by the servlet container) still produce the uniform error body instead of the default one.
 * Internal to the servlet container's error handling, not part of the API, so it is left out of the contract.
 */
@Hidden
@RestController
public class FallbackErrorController implements ErrorController {

    private final ErrorResponseWriter writer;

    public FallbackErrorController(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @RequestMapping("${spring.web.error.path:/error}")
    public void error(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Throwable cause = (Throwable) request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
        // Without these attributes the container did not forward an error here: someone called /error
        // directly. It answers like any unknown path (404, DEBUG log), not with a fake 500 logged as ERROR.
        ErrorCode code = status == null && cause == null
                ? ErrorCode.RESOURCE_NOT_FOUND
                : fromStatus(status instanceof Integer value ? value : 500);
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        writer.write(code, request, response, cause);
    }

    static ErrorCode fromStatus(int status) {
        return switch (status) {
            case 400 -> ErrorCode.MALFORMED_REQUEST;
            case 401 -> ErrorCode.UNAUTHORIZED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.RESOURCE_NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> ErrorCode.NOT_ACCEPTABLE;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 429 -> ErrorCode.TOO_MANY_REQUESTS;
            case 503 -> ErrorCode.SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_ERROR;
        };
    }
}
