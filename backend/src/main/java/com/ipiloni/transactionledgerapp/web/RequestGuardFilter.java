package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.controller.UserApi;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * First, cheapest line of defense for API requests, before any token verification or parsing:
 * <ul>
 *   <li>Rejects bodies whose declared size exceeds the maximum (413).</li>
 *   <li>Rate limits per client IP (429): a strict budget on the auth endpoints, because BCrypt is
 *       deliberately CPU-expensive, and a general budget on the rest, so a single source cannot
 *       flood the service with forged tokens or junk.</li>
 * </ul>
 * {@code X-Forwarded-For} is deliberately not trusted: behind a proxy, configure Tomcat's
 * RemoteIpValve (server.request.header.forwarded.strategy) so that getRemoteAddr() is the real client.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestGuardFilter extends OncePerRequestFilter {

    static final String API_PREFIX = "/api/";
    static final String AUTH_PREFIX = "/api/v1/auth/";

    private final ErrorResponseWriter errorWriter;
    private final ClientRateLimiter rateLimiter;
    private final long maxBodyBytes;
    private final RateLimiterConfig authLimit;
    private final RateLimiterConfig ipLimit;

    public RequestGuardFilter(ErrorResponseWriter errorWriter, ClientRateLimiter rateLimiter,
                              AppProperties properties) {
        this.errorWriter = errorWriter;
        this.rateLimiter = rateLimiter;
        this.maxBodyBytes = properties.request().maxBodyBytes();
        this.authLimit = ClientRateLimiter.perMinute(properties.rateLimit().authPerMinute());
        this.ipLimit = ClientRateLimiter.perMinute(properties.rateLimit().ipPerMinute());
    }

    /** Endpoints that run a BCrypt comparison get the strict per-IP budget. */
    static boolean isCredentialCheck(String uri) {
        return uri.startsWith(AUTH_PREFIX) || uri.equals(UserApi.CHANGE_PASSWORD_PATH);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(API_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > maxBodyBytes) {
            errorWriter.write(ErrorCode.PAYLOAD_TOO_LARGE, request, response, null);
            return;
        }
        boolean authEndpoint = isCredentialCheck(request.getRequestURI());
        String key = (authEndpoint ? "auth-ip:" : "ip:") + request.getRemoteAddr();
        if (!rateLimiter.tryAcquire(key, authEndpoint ? authLimit : ipLimit)) {
            errorWriter.write(ErrorCode.TOO_MANY_REQUESTS, request, response, null);
            return;
        }
        chain.doFilter(request, response);
    }
}
