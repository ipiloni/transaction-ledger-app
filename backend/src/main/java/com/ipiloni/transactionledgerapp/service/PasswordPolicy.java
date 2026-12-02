package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.validation.PasswordRules;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Password rules that Bean Validation cannot express on a single field. Length, character set and the
 * common-password list are checked by the DTO constraints; this adds the BCrypt byte limit and the
 * NIST SP 800-63B context check (no password built from the user's own email). Shared by registration
 * and password change so the rules cannot drift apart.
 */
final class PasswordPolicy {

    /** Shorter local parts ("jo@...") would reject too many innocent passwords. */
    static final int MIN_EMAIL_NAME_LENGTH = 4;

    private PasswordPolicy() {
    }

    /** @param field the request field reported in the error message, e.g. "password" or "newPassword" */
    static void check(String field, String password, String email) {
        if (exceedsBcryptLimit(password)) {
            throw ApiException.onField(ErrorCode.VALIDATION_FAILED, field,
                    "must be at most " + PasswordRules.MAX_UTF8_BYTES + " bytes in UTF-8");
        }
        String emailName = email.substring(0, Math.max(0, email.indexOf('@')));
        if (emailName.length() >= MIN_EMAIL_NAME_LENGTH
                && password.toLowerCase(Locale.ROOT).contains(emailName.toLowerCase(Locale.ROOT))) {
            throw ApiException.onField(ErrorCode.VALIDATION_FAILED, field, "must not contain your email address");
        }
    }

    static boolean exceedsBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > PasswordRules.MAX_UTF8_BYTES;
    }
}
