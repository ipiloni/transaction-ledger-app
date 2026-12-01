package com.ipiloni.transactionledgerapp.support;

import com.ipiloni.transactionledgerapp.config.AppProperties;

import java.time.Duration;
import java.util.List;

/** AppProperties for unit tests, mirroring the defaults in application.yml. */
public final class TestProperties {

    public static final AppProperties.Resilience RESILIENCE = new AppProperties.Resilience(64,
            new AppProperties.Resilience.CircuitBreaker(50, 20, 10, Duration.ofSeconds(30), 3),
            new AppProperties.Resilience.Bulkhead(10, Duration.ofMillis(500)));

    private TestProperties() {
    }

    public static AppProperties with(AppProperties.Jwt jwt, AppProperties.RateLimit rateLimit,
                                     AppProperties.Request request, AppProperties.Resilience resilience) {
        return new AppProperties(jwt, new AppProperties.Cors(List.of("http://localhost:5173")),
                rateLimit, request, resilience);
    }

    public static AppProperties with(AppProperties.Jwt jwt) {
        return with(jwt, new AppProperties.RateLimit(10, 600, 100), new AppProperties.Request(16384), RESILIENCE);
    }
}
