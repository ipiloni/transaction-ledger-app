package com.ipiloni.transactionledgerapp.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings under {@code ledger.*}, validated at startup. */
@Validated
@ConfigurationProperties(prefix = "ledger")
public record LedgerProperties(@Valid @NotNull DemoData demoData) {

    /** A ready-made account with some history, created at startup when enabled (never in tests). */
    public record DemoData(boolean enabled, @NotBlank String fullName, @NotBlank String email,
                           @NotBlank String password) {

        @Override
        public String toString() {
            return "DemoData[enabled=" + enabled + ", email=" + email + ", password=***]";
        }
    }
}
