package com.ipiloni.transactionledgerapp.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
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
        @Valid @NotNull Request request,
        @Valid @NotNull Resilience resilience) {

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

    /**
     * @param authPerMinute requests per minute per IP on the auth endpoints
     * @param ipPerMinute   requests per minute per IP on the rest of the API (checked before authentication)
     * @param userPerMinute requests per minute per authenticated user
     */
    public record RateLimit(@Min(1) int authPerMinute, @Min(1) int ipPerMinute, @Min(1) int userPerMinute) {
    }

    public record Request(@Min(1024) long maxBodyBytes) {
    }

    /**
     * @param maxInFlightRequests API requests processed at once; the excess is rejected immediately
     */
    public record Resilience(@Min(1) int maxInFlightRequests, @Valid @NotNull CircuitBreaker circuitBreaker,
                             @Valid @NotNull Bulkhead bulkhead) {

        /**
         * @param failureRateThreshold    percentage of failed calls that opens the circuit
         * @param slidingWindowSize       number of recent calls evaluated
         * @param minimumNumberOfCalls    calls required before the failure rate is evaluated
         * @param waitInOpenState         how long the circuit stays open before probing
         * @param permittedCallsInHalfOpen probe calls allowed while half-open
         */
        public record CircuitBreaker(@Min(1) @Max(100) int failureRateThreshold, @Min(1) int slidingWindowSize,
                                     @Min(1) int minimumNumberOfCalls, @NotNull Duration waitInOpenState,
                                     @Min(1) int permittedCallsInHalfOpen) {
        }

        /**
         * @param maxConcurrentCalls service calls allowed to run at once; keep it at or below the
         *                           connection pool size so requests never queue inside the pool
         * @param maxWait            how long an extra call may wait for a slot before being shed
         */
        public record Bulkhead(@Min(1) int maxConcurrentCalls, @NotNull Duration maxWait) {
        }
    }
}
