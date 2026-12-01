package com.ipiloni.transactionledgerapp.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.time.Duration;

@Slf4j
@Configuration
public class ResilienceConfig {

    /**
     * Opens when at least half of the last 20 calls (minimum 10) failed because the database was
     * unreachable or too slow, stays open for 30 s, then lets 3 probe calls through.
     */
    @Bean
    CircuitBreaker databaseCircuitBreaker() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(3)
                .recordException(ResilienceConfig::isDatabaseUnavailable)
                .build();
        CircuitBreaker circuitBreaker = CircuitBreaker.of("database", config);
        circuitBreaker.getEventPublisher().onStateTransition(event ->
                log.warn("Database circuit breaker transition {}", event.getStateTransition()));
        return circuitBreaker;
    }

    /** Infrastructure failures only; constraint violations and business errors are not outages. */
    static boolean isDatabaseUnavailable(Throwable failure) {
        return failure instanceof CannotCreateTransactionException
                || failure instanceof DataAccessResourceFailureException
                || failure instanceof TransientDataAccessException
                || failure instanceof RecoverableDataAccessException;
    }
}
