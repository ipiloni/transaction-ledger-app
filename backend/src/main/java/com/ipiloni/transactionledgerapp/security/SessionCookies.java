package com.ipiloni.transactionledgerapp.security;

import org.springframework.http.ResponseCookie;

import java.time.Duration;

/**
 * The browser session cookie that carries the access token.
 * <ul>
 *   <li>{@code __Host-} prefix: the browser only accepts it with Secure, Path=/ and no Domain, so it
 *       cannot be set or shadowed by a sibling subdomain.</li>
 *   <li>HttpOnly: JavaScript (including injected scripts) can never read the token.</li>
 *   <li>SameSite=Strict: never sent on cross-site requests, the first line of CSRF defense.</li>
 * </ul>
 * Browsers treat http://localhost as a secure context, so this also works in local development.
 */
public final class SessionCookies {

    public static final String NAME = "__Host-ledger_session";

    private SessionCookies() {
    }

    public static ResponseCookie create(String token, Duration ttl) {
        return base(token).maxAge(ttl).build();
    }

    /** Same attributes with an empty value and Max-Age=0, so the browser deletes the cookie. */
    public static ResponseCookie expired() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private static ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(true).sameSite("Strict").path("/");
    }
}
