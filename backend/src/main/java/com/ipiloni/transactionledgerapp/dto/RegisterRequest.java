package com.ipiloni.transactionledgerapp.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "New account credentials")
public record RegisterRequest(
        @Schema(description = "Trimmed and lower-cased; must be unique", example = "jane.doe@example.com",
                maxLength = 254)
        @NotBlank @Size(max = 254)
        @Pattern(regexp = ValidationPatterns.EMAIL, message = "must be a valid email address")
        String email,

        @Schema(description = "12 to 72 characters (and at most 72 bytes in UTF-8) after Unicode NFKC "
                        + "normalization, no control characters",
                example = "correct-horse-battery-staple", minLength = 12, maxLength = 72,
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank @Size(min = 12, max = 72)
        @Pattern(regexp = ValidationPatterns.NO_CONTROL_CHARS, message = "contains unsupported characters")
        String password) {

    public RegisterRequest {
        email = InputNormalizer.trimLower(email);
        password = InputNormalizer.password(password);
    }

    /** Never print the password, even in debug output. */
    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + ", password=***]";
    }
}
