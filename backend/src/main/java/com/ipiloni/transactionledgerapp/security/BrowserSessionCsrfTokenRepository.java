package com.ipiloni.transactionledgerapp.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/**
 * Double-submit CSRF cookie ({@code XSRF-TOKEN}, readable by the frontend), written only where a
 * browser session exists or is being created (login). API clients using Bearer tokens never get a
 * pointless Set-Cookie on their responses.
 */
public class BrowserSessionCsrfTokenRepository implements CsrfTokenRepository {

    static final String LOGIN_PATH = "/api/v1/auth/login";

    private final CookieCsrfTokenRepository delegate = CookieCsrfTokenRepository.withHttpOnlyFalse();

    public BrowserSessionCsrfTokenRepository() {
        delegate.setCookieCustomizer(cookie -> cookie.secure(true).sameSite("Strict").path("/"));
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return delegate.generateToken(request);
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        if (token == null || isBrowserSession(request)) {
            delegate.saveToken(token, request, response);
        }
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        return delegate.loadToken(request);
    }

    private static boolean isBrowserSession(HttpServletRequest request) {
        return LOGIN_PATH.equals(request.getRequestURI())
                || CookieOrHeaderBearerTokenResolver.sessionCookie(request) != null;
    }
}
