package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Wraps every public service method in a bulkhead and the "database" circuit breaker, ordered before
 * {@code @Transactional} so connection and commit failures are seen as well.
 *
 * <ul>
 *   <li><b>Bulkhead (outer):</b> caps concurrent calls. Excess load is shed in milliseconds with
 *       503 SERVICE_OVERLOADED instead of piling up in memory. Overload never counts as an outage.</li>
 *   <li><b>Circuit breaker (inner):</b> when the database is failing, fails fast with 503
 *       SERVICE_UNAVAILABLE instead of queuing threads behind a dead database. Business errors
 *       (validation, not found, conflicts) never trip it.</li>
 * </ul>
 * No data is fabricated in either case: an empty history or a fake "accepted" write would be wrong
 * in a ledger.
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseCircuitBreakerAspect {

    private final Bulkhead bulkhead;
    private final CircuitBreaker circuitBreaker;

    public DatabaseCircuitBreakerAspect(Bulkhead databaseBulkhead, CircuitBreaker databaseCircuitBreaker) {
        this.bulkhead = databaseBulkhead;
        this.circuitBreaker = databaseCircuitBreaker;
    }

    @Around("within(com.ipiloni.transactionledgerapp.service..*) && execution(public * *(..))")
    public Object guard(ProceedingJoinPoint joinPoint) throws Throwable {
        try {
            return bulkhead.executeCheckedSupplier(() -> circuitBreaker.executeCheckedSupplier(joinPoint::proceed));
        } catch (BulkheadFullException overloaded) {
            throw new ApiException(ErrorCode.SERVICE_OVERLOADED, overloaded);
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
