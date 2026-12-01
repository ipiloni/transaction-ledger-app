package com.ipiloni.transactionledgerapp.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Login credentials. Only presence and size are validated: any wrong value simply yields
 * INVALID_CREDENTIALS, so the response never hints at which part was wrong.
 */
@Schema(description = "Login credentials")
public record LoginRequest(
        @Schema(example = "jane.doe@example.com", maxLength = 254)
        @NotBlank @Size(max = 254)
        String email,

        @Schema(example = "correct-horse-battery-staple", maxLength = 72, accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank @Size(max = 72)
        String password) {

    public LoginRequest {
        email = InputNormalizer.trimLower(email);
        password = InputNormalizer.password(password);
    }

    /** Never print the password, even in debug output. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
