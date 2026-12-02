package com.ipiloni.transactionledgerapp.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * The single error body returned by every failing request. {@code errors} lists each rejected field when
 * the failure is about specific fields (validation, a bad query parameter) and is omitted otherwise.
 */
@Schema(name = "ErrorResponse", description = "Uniform error body returned by every failing request")
public record ErrorResponse(
        @Schema(description = "Stable machine-readable error code", example = "VALIDATION_FAILED")
        String code,
        @Schema(description = "HTTP status code", example = "400")
        int statusCode,
        @Schema(description = "Human-readable, client-safe description; for field errors, every entry of "
                + "`errors` as \"field: message\" joined by \"; \"",
                example = "amount: must be greater than 0")
        String message,
        @Schema(description = "Every rejected field; present only when the error concerns specific fields")
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<FieldViolation> errors,
        @Schema(description = "UTC time the error was produced", example = "2026-12-01T09:00:00Z")
        Instant timestamp) {
}
