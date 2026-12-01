package com.ipiloni.transactionledgerapp.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

import java.util.function.Supplier;

/**
 * Builds the CSRF filter by hand instead of through {@code http.csrf()}.
 *
 * <p>Why: Spring's resource-server configuration automatically exempts from CSRF every request in
 * which the bearer-token resolver finds a token, assuming that token came from the Authorization
 * header. Our resolver also reads the session cookie, so that exemption would silently switch CSRF
 * off for every cookie-authenticated (browser) request. The filter built here applies only
 * {@link CookieSessionCsrfMatcher}, which is exactly the set of requests that need protection.
 */
public final class CsrfProtection {

    private CsrfProtection() {
    }

    public static CsrfFilter filter(AccessDeniedHandler deniedHandler) {
        CsrfFilter filter = new CsrfFilter(new BrowserSessionCsrfTokenRepository());
        filter.setRequireCsrfProtectionMatcher(new CookieSessionCsrfMatcher());
        filter.setRequestHandler(new EagerCsrfTokenRequestHandler());
        filter.setAccessDeniedHandler(deniedHandler);
        return filter;
    }

    /**
     * Reads the token from the X-XSRF-TOKEN header as sent (double-submit; the value is never embedded
     * in HTML, so BREACH masking is not needed) and loads it eagerly, so the XSRF-TOKEN cookie reaches
     * the browser on its first response rather than only after the first protected request.
     */
    static final class EagerCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {

        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
            super.handle(request, response, csrfToken);
            csrfToken.get();
        }
    }
}
