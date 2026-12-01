package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.validation.NotCommonPassword;
import com.ipiloni.transactionledgerapp.validation.PasswordRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "New account: holder name and credentials")
public record RegisterRequest(
        @Schema(description = "Account holder's name; Unicode NFC-normalized and trimmed", example = "Jane Doe",
                minLength = 2, maxLength = 100)
        @NotBlank @Size(min = 2, max = 100)
        @Pattern(regexp = ValidationPatterns.PERSON_NAME,
                message = "must contain only letters, spaces, apostrophes, dots and hyphens")
        String fullName,

        @Schema(description = "Trimmed and lower-cased; must be unique", example = "jane.doe@example.com",
                maxLength = 254)
        @NotBlank @Size(max = 254)
        @Pattern(regexp = ValidationPatterns.EMAIL, message = "must be a valid email address")
        String email,

        @Schema(description = "12 to 72 characters (and at most 72 bytes in UTF-8) after Unicode NFKC "
                        + "normalization, no control characters, not one of the most common passwords and not "
                        + "containing the email", example = "correct-horse-battery-staple",
                minLength = PasswordRules.MIN_LENGTH, maxLength = PasswordRules.MAX_LENGTH,
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank @Size(min = PasswordRules.MIN_LENGTH, max = PasswordRules.MAX_LENGTH)
        @Pattern(regexp = ValidationPatterns.NO_CONTROL_CHARS, message = "contains unsupported characters")
        @NotCommonPassword
        String password) {

    public RegisterRequest {
        fullName = InputNormalizer.text(fullName);
        email = InputNormalizer.trimLower(email);
        password = InputNormalizer.password(password);
    }

    /** Never print the password, even in debug output. */
    @Override
    public String toString() {
        return "RegisterRequest[fullName=" + fullName + ", email=" + email + ", password=***]";
    }
}
