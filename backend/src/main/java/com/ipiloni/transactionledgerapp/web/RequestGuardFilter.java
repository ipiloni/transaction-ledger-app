package com.ipiloni.transactionledgerapp.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Cheap protections applied to every API request before it reaches a controller:
 * <ul>
 *   <li>Rejects bodies whose declared size exceeds the configured maximum (413).</li>
 *   <li>Rate limits per authenticated user, and per client IP for anonymous calls, with a much
 *       stricter budget on the auth endpoints because BCrypt is deliberately CPU-expensive (429).</li>
 * </ul>
 * Runs inside the security chain, after token authentication, so the user id is known.
 * {@code X-Forwarded-For} is deliberately not trusted: behind a proxy, configure Tomcat's
 * RemoteIpValve (server.forward-headers-strategy) so that getRemoteAddr() is the real client.
 */
public class RequestGuardFilter extends OncePerRequestFilter {

    static final String API_PREFIX = "/api/";
    static final String AUTH_PREFIX = "/api/v1/auth/";
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final ErrorResponseWriter errorWriter;
    private final long maxBodyBytes;
    private final RateLimiterConfig authLimit;
    private final RateLimiterConfig apiLimit;
    // ponytail: in-memory and per instance; move rate limiting to the gateway or Redis when scaling out.
    private final Cache<String, RateLimiter> limiters = Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_CLIENTS)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    public RequestGuardFilter(ErrorResponseWriter errorWriter, AppProperties properties) {
        this.errorWriter = errorWriter;
        this.maxBodyBytes = properties.request().maxBodyBytes();
        this.authLimit = perMinute(properties.rateLimit().authPerMinute());
        this.apiLimit = perMinute(properties.rateLimit().apiPerMinute());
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
        if (!limiterFor(request).acquirePermission()) {
            errorWriter.write(ErrorCode.TOO_MANY_REQUESTS, request, response, null);
            return;
        }
        chain.doFilter(request, response);
    }

    private RateLimiter limiterFor(HttpServletRequest request) {
        boolean authEndpoint = request.getRequestURI().startsWith(AUTH_PREFIX);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String key;
        RateLimiterConfig config;
        if (!authEndpoint && authentication instanceof JwtAuthenticationToken token) {
            key = "user:" + token.getName();
            config = apiLimit;
        } else {
            key = (authEndpoint ? "auth-ip:" : "ip:") + request.getRemoteAddr();
            config = authEndpoint ? authLimit : apiLimit;
        }
        return limiters.get(key, name -> RateLimiter.of(name, config));
    }

    private static RateLimiterConfig perMinute(int permits) {
        return RateLimiterConfig.custom()
                .limitForPeriod(permits)
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .timeoutDuration(Duration.ZERO)
                .build();
    }
}
