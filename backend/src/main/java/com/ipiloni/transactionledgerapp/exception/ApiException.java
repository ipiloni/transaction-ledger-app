package com.ipiloni.transactionledgerapp.exception;

/**
 * The only application exception. The {@link ErrorCode} decides status, message and log level;
 * {@code clientMessage} optionally replaces the default message and must never contain raw user
 * input or internal details. Stack traces are not captured: the error code identifies the failure.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String clientMessage;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.message());
    }

    public ApiException(ErrorCode errorCode, String clientMessage) {
        super(errorCode.name(), null, false, false);
        this.errorCode = errorCode;
        this.clientMessage = clientMessage;
    }

    /** Wraps an infrastructure failure; the cause is kept for (DEBUG-level) diagnostics only. */
    public ApiException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.name(), cause, false, false);
        this.errorCode = errorCode;
        this.clientMessage = errorCode.message();
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public String getClientMessage() {
        return clientMessage;
    }
}
