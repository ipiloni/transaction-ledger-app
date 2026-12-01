package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({
            "jane.doe@example.com, my-jane.doe-secret",
            "jane.doe@example.com, MY-JANE.DOE-SECRET",
            "maria@example.com,    maria2026-strong"})
    void passwordsContainingTheEmailNameAreRejected(String email, String password) {
        assertThatThrownBy(() -> PasswordPolicy.check("password", password, email))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(ex.getClientMessage()).isEqualTo("password: must not contain your email address");
                });
    }

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({
            "jo@example.com,       jo-is-short-enough",   // email names under 4 chars are ignored
            "jane.doe@example.com, correct-horse-battery",
            "no-at-sign,           correct-horse-battery"})
    void unrelatedPasswordsPass(String email, String password) {
        assertThatCode(() -> PasswordPolicy.check("password", password, email)).doesNotThrowAnyException();
    }

    @Test
    void theBcryptByteLimitIsReportedOnTheGivenField() {
        assertThatThrownBy(() -> PasswordPolicy.check("newPassword", "€".repeat(25), "jane@example.com"))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getClientMessage()).isEqualTo("newPassword: must be at most 72 bytes in UTF-8"));
        assertThat(PasswordPolicy.exceedsBcryptLimit("a".repeat(72))).isFalse();
        assertThat(PasswordPolicy.exceedsBcryptLimit("a".repeat(73))).isTrue();
    }
}
