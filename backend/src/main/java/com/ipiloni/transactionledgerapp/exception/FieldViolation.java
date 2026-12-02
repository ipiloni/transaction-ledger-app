package com.ipiloni.transactionledgerapp.exception;

import io.swagger.v3.oas.annotations.media.Schema;

/** One rejected request field (a JSON property or a query parameter) and why it was rejected. */
@Schema(name = "FieldViolation", description = "One rejected field and the reason")
public record FieldViolation(
        @Schema(description = "Request field name", example = "amount", requiredMode = Schema.RequiredMode.REQUIRED)
        String field,
        @Schema(description = "Client-safe reason", example = "must be greater than 0",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String message) {

    /** "field: message", the form each violation takes inside the error's {@code message}. */
    public String text() {
        return field + ": " + message;
    }
}
