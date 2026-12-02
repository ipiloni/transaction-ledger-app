package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.exception.ErrorResponse;
import com.ipiloni.transactionledgerapp.exception.FieldViolation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The single place where error bodies are built and errors are logged. Used by the MVC exception
 * handler, the security entry points, the request guard filter and the fallback /error controller,
 * so every failure has the same shape and follows the same logging policy.
 *
 * <p>Logging policy: one line with code, status, method, path and the exception class name only.
 * Exception messages are never logged (they may contain user data or SQL) and stack traces are only
 * emitted when DEBUG is enabled for this logger.
 */
@Slf4j
@Component
public class ErrorResponseWriter {

    static final String RETRY_AFTER_RATE_LIMIT_SECONDS = "60";
    static final String RETRY_AFTER_UNAVAILABLE_SECONDS = "30";
    static final String RETRY_AFTER_OVERLOADED_SECONDS = "5";
    private static final int MAX_LOGGED_PATH_LENGTH = 200;
    private static final Pattern NON_PRINTABLE = Pattern.compile("[^\\x20-\\x7E]");

    private final JsonMapper jsonMapper;
    private final Clock clock;

    public ErrorResponseWriter(JsonMapper jsonMapper, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** For MVC handlers: content negotiation already succeeded, so a ResponseEntity is fine. */
    public ResponseEntity<ErrorResponse> toResponseEntity(ErrorCode code, String message,
                                                          HttpServletRequest request, Throwable cause) {
        return toResponseEntity(code, message, List.of(), request, cause);
    }

    /** Field errors: listed in {@code errors} and joined into the message as "field: message; ...". */
    public ResponseEntity<ErrorResponse> toResponseEntity(ErrorCode code, List<FieldViolation> violations,
                                                          HttpServletRequest request, Throwable cause) {
        String message = violations.stream().map(FieldViolation::text).collect(Collectors.joining("; "));
        return toResponseEntity(code, message, violations, request, cause);
    }

    public ResponseEntity<ErrorResponse> toResponseEntity(ErrorCode code, String message,
                                                          List<FieldViolation> violations,
                                                          HttpServletRequest request, Throwable cause) {
        log(code, request, cause);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(code.status())
                .contentType(MediaType.APPLICATION_JSON);
        String retryAfter = retryAfter(code);
        if (retryAfter != null) {
            builder.header(HttpHeaders.RETRY_AFTER, retryAfter);
        }
        return builder.body(new ErrorResponse(code.name(), code.status().value(), message, violations,
                Instant.now(clock)));
    }

    /** For filters and other places outside MVC: writes the JSON body straight to the response. */
    public void write(ErrorCode code, String message, HttpServletRequest request, HttpServletResponse response,
                      Throwable cause) throws IOException {
        log(code, request, cause);
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        // Responses written here may bypass Spring Security's header writer (filters that run before it).
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        String retryAfter = retryAfter(code);
        if (retryAfter != null) {
            response.setHeader(HttpHeaders.RETRY_AFTER, retryAfter);
        }
        jsonMapper.writeValue(response.getOutputStream(),
                new ErrorResponse(code.name(), code.status().value(), message, List.of(), Instant.now(clock)));
    }

    public void write(ErrorCode code, HttpServletRequest request, HttpServletResponse response,
                      Throwable cause) throws IOException {
        write(code, code.message(), request, response, cause);
    }

    private static String retryAfter(ErrorCode code) {
        return switch (code) {
            case TOO_MANY_REQUESTS -> RETRY_AFTER_RATE_LIMIT_SECONDS;
            case SERVICE_UNAVAILABLE -> RETRY_AFTER_UNAVAILABLE_SECONDS;
            case SERVICE_OVERLOADED -> RETRY_AFTER_OVERLOADED_SECONDS;
            default -> null;
        };
    }

    private static void log(ErrorCode code, HttpServletRequest request, Throwable cause) {
        // Checked first: under a flood most rejections log at a disabled level, and building the
        // arguments (path sanitizing, cause lookup) would be wasted work on every request.
        if (!log.isEnabledForLevel(code.logLevel())) {
            return;
        }
        Throwable rootCause = cause instanceof ApiException api && api.getCause() != null ? api.getCause() : cause;
        String causeName = rootCause == null ? "-" : rootCause.getClass().getSimpleName();
        log.atLevel(code.logLevel())
                .log("Request failed code={} status={} method={} path={} cause={}",
                        code.name(), code.status().value(), request.getMethod(),
                        sanitize(request.getRequestURI()), causeName);
        if (rootCause != null && log.isDebugEnabled()) {
            log.debug("Stack trace for code={}", code.name(), rootCause);
        }
    }

    /** Keeps log lines single-line and bounded even if a client sends an odd path. */
    static String sanitize(String value) {
        if (value == null) {
            return "-";
        }
        String printable = NON_PRINTABLE.matcher(value).replaceAll("?");
        return printable.length() > MAX_LOGGED_PATH_LENGTH
                ? printable.substring(0, MAX_LOGGED_PATH_LENGTH) + "..."
                : printable;
    }
}
