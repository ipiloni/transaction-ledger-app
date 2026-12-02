package com.ipiloni.transactionledgerapp.exception;

import org.slf4j.event.Level;
import org.springframework.http.HttpStatus;

/**
 * Single catalogue of every error the API can return. Clients map on {@link #name()}.
 * Messages are fixed and client-safe; the log level decides how loudly each one is recorded.
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed", Level.DEBUG),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Malformed request body", Level.DEBUG),
    INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "Invalid request parameter", Level.DEBUG),
    CURRENT_PASSWORD_INCORRECT(HttpStatus.BAD_REQUEST, "currentPassword: is incorrect", Level.INFO),
    INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "'from' must not be after 'to'", Level.DEBUG),
    // Codes an attacker can trigger at high volume log at DEBUG: one line per rejected request would
    // turn every cheap rejection into a log write and amplify a flood (measured in the load tests).
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication is required", Level.DEBUG),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid email or password", Level.INFO),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied", Level.WARN),
    CSRF_TOKEN_INVALID(HttpStatus.FORBIDDEN, "Missing or invalid CSRF token", Level.WARN),
    CORS_ORIGIN_NOT_ALLOWED(HttpStatus.FORBIDDEN, "Origin not allowed", Level.DEBUG),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "Transaction not found", Level.DEBUG),
    RECIPIENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Recipient not found", Level.DEBUG),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found", Level.DEBUG),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method not allowed", Level.DEBUG),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "Email is already registered", Level.INFO),
    RECIPIENT_ALREADY_SAVED(HttpStatus.CONFLICT, "This IBAN is already in your recipients", Level.DEBUG),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Request body is too large", Level.DEBUG),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported content type", Level.DEBUG),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Requested response type is not supported", Level.DEBUG),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency key was already used with a different request", Level.WARN),
    RECIPIENT_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT, "You cannot save more recipients", Level.DEBUG),
    EXPORT_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT,
            "Too many transactions to export at once; narrow the dates or the direction", Level.DEBUG),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Too many requests, retry later", Level.DEBUG),
    SERVICE_OVERLOADED(HttpStatus.SERVICE_UNAVAILABLE, "Service is busy, retry shortly", Level.DEBUG),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service temporarily unavailable, retry later", Level.WARN),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", Level.ERROR);

    private final HttpStatus status;
    private final String message;
    private final Level logLevel;

    ErrorCode(HttpStatus status, String message, Level logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }

    public Level logLevel() {
        return logLevel;
    }
}
