package com.ipiloni.transactionledgerapp.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/** Application settings under the {@code app.*} prefix, validated at startup (fail fast). */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Cors cors,
        @Valid @NotNull RateLimit rateLimit,
        @Valid @NotNull Request request) {

    /**
     * @param secret HMAC-SHA256 signing key; must be at least 32 bytes (256 bits)
     * @param ttl    access token lifetime
     */
    public record Jwt(@NotBlank String secret, @NotBlank String issuer, @NotNull Duration ttl) {

        @Override
        public String toString() {
            return "Jwt[issuer=" + issuer + ", ttl=" + ttl + ", secret=***]";
        }
    }

    public record Cors(@NotEmpty List<String> allowedOrigins) {
    }

    public record RateLimit(@Min(1) int authPerMinute, @Min(1) int apiPerMinute) {
    }

    public record Request(@Min(1024) long maxBodyBytes) {
    }
}
