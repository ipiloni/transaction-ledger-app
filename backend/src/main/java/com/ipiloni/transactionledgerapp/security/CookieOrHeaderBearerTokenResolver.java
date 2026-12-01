package com.ipiloni.transactionledgerapp.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * Finds the access token in the {@code Authorization: Bearer} header (API clients) or, when there is
 * no Authorization header at all, in the session cookie (the browser frontend).
 *
 * <p>The cookie is ignored on the public authentication endpoints: otherwise a browser holding an
 * expired session cookie would be rejected with 401 by the very login call meant to replace it.
 */
public class CookieOrHeaderBearerTokenResolver implements BearerTokenResolver {

    static final String PUBLIC_AUTH_PREFIX = "/api/v1/auth/";

    private final DefaultBearerTokenResolver headerResolver = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        // Any Authorization header (even a non-Bearer one) rules out the cookie, so the CSRF check in
        // CookieSessionCsrfMatcher, which skips requests with that header, is never skipped for a
        // cookie-authenticated request.
        if (request.getHeader(HttpHeaders.AUTHORIZATION) != null
                || request.getRequestURI().startsWith(PUBLIC_AUTH_PREFIX)) {
            return headerResolver.resolve(request);
        }
        return sessionCookie(request);
    }

    /** The cookie's token, or null when absent or empty. */
    static String sessionCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (SessionCookies.NAME.equals(cookie.getName()) && !cookie.getValue().isEmpty()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
