package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;

/**
 * The single place where error bodies are built and errors are logged. Used by the MVC exception
 * handler, the security entry points, the request filters and the fallback /error controller, so
 * every failure has the same shape and the same logging policy.
 *
 * <p>Logging policy: one line with code, status, method, path and the exception class name only.
 * Exception messages are never logged (they may contain user data or SQL) and stack traces are only
 * emitted when DEBUG is enabled for this logger.
 */
@Slf4j
@Component
public class ErrorResponseWriter {

    private static final int MAX_LOGGED_PATH_LENGTH = 200;

    private final JsonMapper jsonMapper;

    public ErrorResponseWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public ResponseEntity<ErrorResponse> toResponseEntity(ErrorCode code, String message,
                                                          HttpServletRequest request, Throwable cause) {
        log(code, request, cause);
        return ResponseEntity.status(code.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body(code, message));
    }

    public void write(ErrorCode code, HttpServletRequest request, HttpServletResponse response,
                      Throwable cause) throws IOException {
        log(code, request, cause);
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), body(code, code.message()));
    }

    private static ErrorResponse body(ErrorCode code, String message) {
        return new ErrorResponse(code.name(), code.status().value(), message, Instant.now());
    }

    private static void log(ErrorCode code, HttpServletRequest request, Throwable cause) {
        String causeName = cause == null ? "-" : cause.getClass().getSimpleName();
        log.atLevel(code.logLevel())
                .log("Request failed code={} status={} method={} path={} cause={}",
                        code.name(), code.status().value(), request.getMethod(),
                        sanitize(request.getRequestURI()), causeName);
        if (cause != null && log.isDebugEnabled()) {
            log.debug("Stack trace for code={}", code.name(), cause);
        }
    }

    /** Keeps log lines single-line and bounded even if a client sends an odd path. */
    static String sanitize(String value) {
        if (value == null) {
            return "-";
        }
        String printable = value.replaceAll("[^\\x20-\\x7E]", "?");
        return printable.length() > MAX_LOGGED_PATH_LENGTH
                ? printable.substring(0, MAX_LOGGED_PATH_LENGTH) + "..."
                : printable;
    }
}
