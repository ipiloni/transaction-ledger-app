package com.ipiloni.transactionledgerapp.exception;

/**
 * The only application exception. The {@link ErrorCode} decides status, message and log level;
 * {@code clientMessage} optionally replaces the default message and must never contain user input
 * or internal details.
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

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public String getClientMessage() {
        return clientMessage;
    }
}
