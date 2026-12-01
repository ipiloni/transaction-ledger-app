package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Per-user budget (429), applied after token authentication so the user is known. Covers what the
 * per-IP limit cannot: one token (e.g. a stolen one) used from many IPs. Registered inside the
 * security chain by {@code SecurityConfig}, not as a standalone servlet filter.
 */
public class UserRateLimitFilter extends OncePerRequestFilter {

    private final ErrorResponseWriter errorWriter;
    private final ClientRateLimiter rateLimiter;
    private final RateLimiterConfig userLimit;

    public UserRateLimitFilter(ErrorResponseWriter errorWriter, ClientRateLimiter rateLimiter,
                               AppProperties properties) {
        this.errorWriter = errorWriter;
        this.rateLimiter = rateLimiter;
        this.userLimit = ClientRateLimiter.perMinute(properties.rateLimit().userPerMinute());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                && !rateLimiter.tryAcquire("user:" + token.getName(), userLimit)) {
            errorWriter.write(ErrorCode.TOO_MANY_REQUESTS, request, response, null);
            return;
        }
        chain.doFilter(request, response);
    }
}
