package com.ipiloni.transactionledgerapp.exception;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** The single error body returned by every failing request. */
@Schema(name = "ErrorResponse", description = "Uniform error body returned by every failing request")
public record ErrorResponse(
        @Schema(description = "Stable machine-readable error code", example = "VALIDATION_FAILED")
        String code,
        @Schema(description = "HTTP status code", example = "400")
        int statusCode,
        @Schema(description = "Human-readable, client-safe description",
                example = "amount: must be greater than 0")
        String message,
        @Schema(description = "UTC time the error was produced", example = "2026-12-01T09:00:00Z")
        Instant timestamp) {
}
