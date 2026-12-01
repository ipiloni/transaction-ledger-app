package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Wraps every public service method in the "database" circuit breaker. Ordered before
 * {@code @Transactional} so connection and commit failures are counted as well.
 *
 * <p>Fallback: when the database is failing or the circuit is open, the request fails fast with
 * 503 SERVICE_UNAVAILABLE and a Retry-After header instead of queuing threads behind a dead
 * database. No data is fabricated: an empty history or a fake "accepted" write would be wrong in a
 * ledger. Business errors (validation, not found, conflicts) never trip the circuit.
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseCircuitBreakerAspect {

    private final CircuitBreaker circuitBreaker;

    public DatabaseCircuitBreakerAspect(CircuitBreaker databaseCircuitBreaker) {
        this.circuitBreaker = databaseCircuitBreaker;
    }

    @Around("within(com.ipiloni.transactionledgerapp.service..*) && execution(public * *(..))")
    public Object guard(ProceedingJoinPoint joinPoint) throws Throwable {
        try {
            return circuitBreaker.executeCheckedSupplier(joinPoint::proceed);
        } catch (CallNotPermittedException open) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, open);
        } catch (Throwable failure) {
            if (ResilienceConfig.isDatabaseUnavailable(failure)) {
                throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, failure);
            }
            throw failure;
        }
    }
}
