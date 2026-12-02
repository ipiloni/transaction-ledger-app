package com.ipiloni.transactionledgerapp.exception;

import lombok.Getter;

import java.util.List;

/**
 * The only application exception. The {@link ErrorCode} decides status, message and log level;
 * {@code clientMessage} optionally replaces the default message and must never contain raw user
 * input or internal details. Stack traces are not captured: the error code identifies the failure.
 */
@Getter
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String clientMessage;
    /** The rejected field, when the error is about one ({@link #onField}); empty otherwise. */
    private final List<FieldViolation> violations;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.message());
    }

    public ApiException(ErrorCode errorCode, String clientMessage) {
        this(errorCode, clientMessage, List.of(), null);
    }

    /** Wraps an infrastructure failure; the cause is kept for (DEBUG-level) diagnostics only. */
    public ApiException(ErrorCode errorCode, Throwable cause) {
        this(errorCode, errorCode.message(), List.of(), cause);
    }

    private ApiException(ErrorCode errorCode, String clientMessage, List<FieldViolation> violations, Throwable cause) {
        super(errorCode.name(), cause, false, false);
        this.errorCode = errorCode;
        this.clientMessage = clientMessage;
        this.violations = violations;
    }

    /** An error about one request field: listed in {@code errors} and shown as "field: message". */
    public static ApiException onField(ErrorCode errorCode, String field, String message) {
        FieldViolation violation = new FieldViolation(field, message);
        return new ApiException(errorCode, violation.text(), List.of(violation), null);
    }
}
