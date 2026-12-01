package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.Semaphore;

/**
 * Caps the number of API requests being processed at once and rejects the excess immediately
 * with 503 SERVICE_OVERLOADED, before any expensive work (token verification, JSON parsing,
 * database). Under a flood this keeps latency for admitted requests low and memory bounded, instead
 * of letting every request queue and slow everyone down. Runs after {@link RequestGuardFilter}, so an
 * abusive IP is cut by its own rate limit before it can take global capacity.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class LoadSheddingFilter extends OncePerRequestFilter {

    private final Semaphore inFlight;
    private final ErrorResponseWriter errorWriter;

    public LoadSheddingFilter(AppProperties properties, ErrorResponseWriter errorWriter) {
        this.inFlight = new Semaphore(properties.resilience().maxInFlightRequests());
        this.errorWriter = errorWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(RequestGuardFilter.API_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!inFlight.tryAcquire()) {
            errorWriter.write(ErrorCode.SERVICE_OVERLOADED, request, response, null);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            inFlight.release();
        }
    }
}
