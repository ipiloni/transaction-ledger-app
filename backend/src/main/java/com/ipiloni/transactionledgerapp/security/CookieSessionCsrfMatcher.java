package com.ipiloni.transactionledgerapp.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.Set;

/**
 * Decides which requests need a CSRF token: only state-changing requests that would be authenticated
 * by the session cookie. A forged cross-site request can carry cookies automatically, but it can never
 * set an Authorization header, so Bearer clients (Postman, curl, other services) need no CSRF token.
 * The public auth endpoints are exempt as well (they have no session to abuse; SameSite=Strict and
 * the JSON-only content type cover them).
 */
public class CookieSessionCsrfMatcher implements RequestMatcher {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    public boolean matches(HttpServletRequest request) {
        return !SAFE_METHODS.contains(request.getMethod())
                && request.getHeader(HttpHeaders.AUTHORIZATION) == null
                && !request.getRequestURI().startsWith(CookieOrHeaderBearerTokenResolver.PUBLIC_AUTH_PREFIX)
                && CookieOrHeaderBearerTokenResolver.sessionCookie(request) != null;
    }
}
