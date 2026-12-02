package com.ipiloni.transactionledgerapp.config;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.TransactionException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import java.sql.SQLException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;

@Slf4j
@Configuration
public class ResilienceConfig {

    /**
     * Opens when the configured share of recent calls failed because the database was unreachable
     * or too slow (app.resilience.circuit-breaker.*), then probes again after the wait.
     */
    @Bean
    CircuitBreaker databaseCircuitBreaker(AppProperties properties) {
        AppProperties.Resilience.CircuitBreaker settings = properties.resilience().circuitBreaker();
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(settings.slidingWindowSize())
                .minimumNumberOfCalls(settings.minimumNumberOfCalls())
                .failureRateThreshold(settings.failureRateThreshold())
                .waitDurationInOpenState(settings.waitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(settings.permittedCallsInHalfOpen())
                .recordException(ResilienceConfig::isDatabaseUnavailable)
                .build();
        CircuitBreaker circuitBreaker = CircuitBreaker.of("database", config);
        circuitBreaker.getEventPublisher().onStateTransition(event ->
                log.warn("Database circuit breaker transition {}", event.getStateTransition()));
        return circuitBreaker;
    }

    /**
     * Load shedding: caps concurrent service calls (app.resilience.bulkhead.*). Without it, virtual
     * threads remove all backpressure: every request queues for a pool connection while holding its
     * memory, which under a spike ends in heap exhaustion and pool timeouts that look like an outage.
     */
    @Bean
    Bulkhead databaseBulkhead(AppProperties properties) {
        AppProperties.Resilience.Bulkhead settings = properties.resilience().bulkhead();
        return Bulkhead.of("database", BulkheadConfig.custom()
                .maxConcurrentCalls(settings.maxConcurrentCalls())
                .maxWaitDuration(settings.maxWait())
                .build());
    }

    /**
     * Infrastructure failures only; constraint violations and business errors are not outages.
     * The whole cause chain is inspected because a lost connection can surface wrapped in a generic
     * exception (e.g. a socket timeout inside JpaSystemException).
     */
    static boolean isDatabaseUnavailable(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof CannotCreateTransactionException
                    || current instanceof DataAccessResourceFailureException
                    || current instanceof TransientDataAccessException
                    || current instanceof RecoverableDataAccessException
                    // Commit/rollback failing at the JDBC level means the connection is gone.
                    || current instanceof TransactionSystemException
                    || current instanceof TransactionException
                    || current instanceof SQLTransientException
                    || current instanceof SQLRecoverableException
                    || current instanceof SQLException sql && isConnectionState(sql.getSQLState())) {
                return true;
            }
            // An exception may override getCause() to return itself; stop instead of looping forever.
            if (current.getCause() == current) {
                break;
            }
        }
        return false;
    }

    /** SQLState class 08 = connection exception (SQL standard). */
    private static boolean isConnectionState(String sqlState) {
        return sqlState != null && sqlState.startsWith("08");
    }
}
