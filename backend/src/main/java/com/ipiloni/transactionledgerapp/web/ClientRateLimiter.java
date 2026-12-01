package com.ipiloni.transactionledgerapp.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Per-client token buckets (one per IP or user key), held in a bounded cache so a flood of distinct
 * clients cannot exhaust memory.
 */
// ponytail: in-memory and per instance; move rate limiting to the gateway or Redis when scaling out.
@Component
public class ClientRateLimiter {

    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final Cache<String, RateLimiter> limiters = Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_CLIENTS)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    /** Takes one permit from the client's bucket; never blocks. */
    public boolean tryAcquire(String key, RateLimiterConfig config) {
        return limiters.get(key, name -> RateLimiter.of(name, config)).acquirePermission();
    }

    public static RateLimiterConfig perMinute(int permits) {
        return RateLimiterConfig.custom()
                .limitForPeriod(permits)
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .timeoutDuration(Duration.ZERO)
                .build();
    }
}
