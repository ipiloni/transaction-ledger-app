package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseCircuitBreakerAspectTest {

    private final CircuitBreaker circuitBreaker = new ResilienceConfig().databaseCircuitBreaker();
    private final DatabaseCircuitBreakerAspect aspect = new DatabaseCircuitBreakerAspect(circuitBreaker);

    static Stream<Throwable> outages() {
        return Stream.of(
                new CannotCreateTransactionException("no connection"),
                new DataAccessResourceFailureException("down"),
                new QueryTimeoutException("slow"),
                new CannotAcquireLockException("lock"),
                new TransactionSystemException("rollback failed"),
                new JpaSystemException(new RuntimeException(new SQLTransientConnectionException("pool timeout"))),
                new JpaSystemException(new RuntimeException(new SQLException("io", "08006"))),
                new JpaSystemException(new org.hibernate.TransactionException("Unable to rollback")));
    }

    static Stream<Throwable> businessErrors() {
        return Stream.of(
                new ApiException(ErrorCode.VALIDATION_FAILED),
                new DataIntegrityViolationException("constraint"),
                new IllegalArgumentException("bug"),
                new JpaSystemException(new RuntimeException(new SQLException("syntax", "42601"))),
                new JpaSystemException(new RuntimeException(new SQLException("no state"))));
    }

    @ParameterizedTest
    @MethodSource("outages")
    void databaseOutagesAreClassifiedAndBecome503(Throwable failure) throws Throwable {
        assertThat(ResilienceConfig.isDatabaseUnavailable(failure)).isTrue();
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        when(joinPoint.proceed()).thenThrow(failure);

        assertThatThrownBy(() -> aspect.guard(joinPoint))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
                    assertThat(ex.getCause()).isSameAs(failure);
                });
        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("businessErrors")
    void businessErrorsPassThroughWithoutTrippingTheCircuit(Throwable failure) throws Throwable {
        assertThat(ResilienceConfig.isDatabaseUnavailable(failure)).isFalse();
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        when(joinPoint.proceed()).thenThrow(failure);

        assertThatThrownBy(() -> aspect.guard(joinPoint)).isSameAs(failure);
        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void successfulCallsReturnTheirResult() throws Throwable {
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        when(joinPoint.proceed()).thenReturn("result");

        assertThat(aspect.guard(joinPoint)).isEqualTo("result");
        assertThat(circuitBreaker.getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
    }

    @Test
    void circuitOpensAfterRepeatedOutagesAndThenFailsFastWithoutCallingTheService() throws Throwable {
        ProceedingJoinPoint failing = mock(ProceedingJoinPoint.class);
        when(failing.proceed()).thenThrow(new CannotCreateTransactionException("down"));
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> aspect.guard(failing)).isInstanceOf(ApiException.class);
        }
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        ProceedingJoinPoint healthy = mock(ProceedingJoinPoint.class);
        assertThatThrownBy(() -> aspect.guard(healthy))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        verify(healthy, never()).proceed();
    }

    @Test
    void selfReferencingCauseChainsTerminate() {
        Throwable selfCaused = new RuntimeException() {
            @Override
            public synchronized Throwable getCause() {
                return this;
            }
        };
        assertThat(ResilienceConfig.isDatabaseUnavailable(selfCaused)).isFalse();
    }
}
