package com.ipiloni.transactionledgerapp.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class CookieSessionCsrfMatcherTest {

    private final CookieSessionCsrfMatcher matcher = new CookieSessionCsrfMatcher();

    private static MockHttpServletRequest request(String method, String uri, boolean withSession) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        if (withSession) {
            request.setCookies(new Cookie(SessionCookies.NAME, "token"));
        }
        return request;
    }

    @Test
    void cookieAuthenticatedWritesRequireCsrf() {
        assertThat(matcher.matches(request("POST", "/api/v1/transactions", true))).isTrue();
        assertThat(matcher.matches(request("PUT", "/api/v1/users/me/password", true))).isTrue();
    }

    @Test
    void readsBearerCallsAnonymousCallsAndAuthEndpointsDoNot() {
        assertThat(matcher.matches(request("GET", "/api/v1/transactions", true))).isFalse();
        assertThat(matcher.matches(request("POST", "/api/v1/transactions", false))).isFalse();
        assertThat(matcher.matches(request("POST", "/api/v1/auth/login", true))).isFalse();
        MockHttpServletRequest bearer = request("POST", "/api/v1/transactions", true);
        bearer.addHeader("Authorization", "Bearer x");
        assertThat(matcher.matches(bearer)).isFalse();
    }

    @Test
    void emptyCookieIsNoSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transactions");
        request.setCookies(new Cookie(SessionCookies.NAME, ""));
        assertThat(matcher.matches(request)).isFalse();
        assertThat(CookieOrHeaderBearerTokenResolver.sessionCookie(new MockHttpServletRequest())).isNull();
    }
}
