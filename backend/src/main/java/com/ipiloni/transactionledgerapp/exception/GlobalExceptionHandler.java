package com.ipiloni.transactionledgerapp.exception;

import com.ipiloni.transactionledgerapp.web.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Translates every exception raised inside Spring MVC into the uniform {@link ErrorResponse}.
 * Client messages are built only from our own constraint messages and our own field names, never
 * from raw exception messages, so no internal detail (SQL, class names, stack traces) can leak.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Only identifiers that look like our own JSON property names are echoed back. */
    private static final Pattern SAFE_FIELD_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]{0,63}$");

    private final ErrorResponseWriter writer;

    public GlobalExceptionHandler(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handleApi(ApiException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ex.getErrorCode(), ex.getClientMessage(), ex.getViolations(), request, ex);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.VALIDATION_FAILED, ordered(ex.getBindingResult().getFieldErrors()
                .stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))), request, ex);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> handleParameterValidation(HandlerMethodValidationException ex,
                                                            HttpServletRequest request) {
        List<FieldViolation> violations = ordered(ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldViolation(
                                parameterName(result.getMethodParameter().getParameterName(), error),
                                error.getDefaultMessage()))));
        ErrorCode code = ex.getParameterValidationResults().stream()
                .anyMatch(result -> result.getMethodParameter().hasParameterAnnotation(RequestBody.class))
                ? ErrorCode.VALIDATION_FAILED
                : ErrorCode.INVALID_PARAMETER;
        return writer.toResponseEntity(code, violations, request, ex);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        String field = ex.getMostSpecificCause() instanceof JacksonException jackson ? jsonPath(jackson) : "";
        if (field.isEmpty()) {
            return writer.toResponseEntity(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.message(),
                    request, ex);
        }
        return writer.toResponseEntity(ErrorCode.MALFORMED_REQUEST,
                List.of(new FieldViolation(field, "invalid, unexpected or unknown value")), request, ex);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        // The cause message is only shown for IllegalArgumentExceptions raised by our own converters.
        String detail = ex.getMostSpecificCause() instanceof IllegalArgumentException iae
                && iae.getMessage() != null && iae.getMessage().startsWith("must be one of")
                ? iae.getMessage()
                : "invalid value";
        return writer.toResponseEntity(ErrorCode.INVALID_PARAMETER,
                List.of(new FieldViolation(safe(ex.getName()), detail)), request, ex);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
                                                         HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.INVALID_PARAMETER,
                List.of(new FieldViolation(safe(ex.getParameterName()), "is required")), request, ex);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.INVALID_PARAMETER,
                List.of(new FieldViolation(safe(ex.getHeaderName()), "is required")), request, ex);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMethod(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.METHOD_NOT_ALLOWED, ErrorCode.METHOD_NOT_ALLOWED.message(), request, ex);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                ErrorCode.UNSUPPORTED_MEDIA_TYPE.message(), request, ex);
    }

    /** The client refuses JSON, so the body is written directly instead of through content negotiation. */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    void handleNotAcceptable(HttpMediaTypeNotAcceptableException ex, HttpServletRequest request,
                             HttpServletResponse response) throws IOException {
        writer.write(ErrorCode.NOT_ACCEPTABLE, request, response, ex);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    ResponseEntity<ErrorResponse> handleNotFound(Exception ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.RESOURCE_NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND.message(), request, ex);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.UNAUTHORIZED, ErrorCode.UNAUTHORIZED.message(), request, ex);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.FORBIDDEN, ErrorCode.FORBIDDEN.message(), request, ex);
    }

    /** Last resort: generic 500 with a fixed message; details stay in the (DEBUG) logs. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        return writer.toResponseEntity(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.message(), request, ex);
    }

    /** A stable order (as the joined message reads) and no repeats when two constraints say the same. */
    private static List<FieldViolation> ordered(Stream<FieldViolation> violations) {
        return violations.sorted(Comparator.comparing(FieldViolation::text)).distinct().toList();
    }

    private static String parameterName(String declaredName, MessageSourceResolvable error) {
        if (error instanceof FieldError fieldError) {
            return safe(fieldError.getField());
        }
        return safe(declaredName);
    }

    private static String jsonPath(JacksonException ex) {
        return ex.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull)
                .collect(Collectors.collectingAndThen(Collectors.joining("."), GlobalExceptionHandler::safeOrEmpty));
    }

    private static String safe(String name) {
        String value = safeOrEmpty(name);
        return value.isEmpty() ? "parameter" : value;
    }

    private static String safeOrEmpty(String name) {
        return name != null && SAFE_FIELD_NAME.matcher(name).matches() ? name : "";
    }
}
