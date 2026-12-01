package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.validation.NotCommonPassword;
import com.ipiloni.transactionledgerapp.validation.PasswordRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Password change for the authenticated user")
public record ChangePasswordRequest(
        @Schema(description = "The password in use today", accessMode = Schema.AccessMode.WRITE_ONLY,
                maxLength = PasswordRules.MAX_LENGTH)
        @NotBlank @Size(max = PasswordRules.MAX_LENGTH)
        String currentPassword,

        @Schema(description = "Same rules as registration: 12 to 72 characters (at most 72 bytes in UTF-8) after "
                + "Unicode NFKC normalization, not a common password, not containing the email, and different "
                + "from the current one", accessMode = Schema.AccessMode.WRITE_ONLY,
                minLength = PasswordRules.MIN_LENGTH, maxLength = PasswordRules.MAX_LENGTH)
        @NotBlank @Size(min = PasswordRules.MIN_LENGTH, max = PasswordRules.MAX_LENGTH)
        @Pattern(regexp = ValidationPatterns.NO_CONTROL_CHARS, message = "contains unsupported characters")
        @NotCommonPassword
        String newPassword) {

    public ChangePasswordRequest {
        currentPassword = InputNormalizer.password(currentPassword);
        newPassword = InputNormalizer.password(newPassword);
    }

    /** Never print passwords, even in debug output. */
    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
    }
}
