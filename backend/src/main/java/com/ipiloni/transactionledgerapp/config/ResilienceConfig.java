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
import org.springframework.transaction.TransactionSystemException;

import java.sql.SQLException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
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
                    || current instanceof org.hibernate.TransactionException
                    || current instanceof SQLTransientException
                    || current instanceof SQLRecoverableException
                    || current instanceof SQLException sql && isConnectionState(sql.getSQLState())) {
                return true;
            }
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
