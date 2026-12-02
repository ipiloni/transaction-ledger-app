package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import com.ipiloni.transactionledgerapp.validation.IsoCurrencyValidator;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The browser flow: HttpOnly session cookie + double-submit CSRF token, next to unchanged Bearer clients. */
class CookieSessionIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "browser@example.com";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    private Cookie session;
    private Cookie csrf;

    @BeforeEach
    void logInLikeABrowser() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registration(EMAIL, PASSWORD))).andExpect(status().isCreated());
        MockHttpServletResponse login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials(EMAIL, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse();
        session = login.getCookie(SessionCookies.NAME);
        csrf = login.getCookie(CSRF_COOKIE);
    }

    @Test
    void loginSetsAHardenedSessionCookieAndAReadableCsrfCookie() throws Exception {
        assertThat(session).isNotNull();
        assertThat(session.getValue()).isNotBlank();
        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getSecure()).isTrue();
        assertThat(session.getPath()).isEqualTo("/");
        assertThat(session.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(session.getMaxAge()).isEqualTo(900); // test profile TTL: 15 minutes

        assertThat(csrf).isNotNull();
        assertThat(csrf.isHttpOnly()).isFalse(); // the frontend must read it to send it back as a header
        assertThat(csrf.getSecure()).isTrue();
        assertThat(csrf.getAttribute("SameSite")).isEqualTo("Strict");
    }

    @Test
    void theCookieAloneAuthenticatesReads() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL));
        mockMvc.perform(get("/api/v1/transactions").cookie(session)).andExpect(status().isOk());
    }

    @Test
    void stateChangingRequestsWithTheCookieNeedTheCsrfToken() throws Exception {
        mockMvc.perform(post("/api/v1/transactions").cookie(session).contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("10", "EUR")))
                .andExpect(errorBody("CSRF_TOKEN_INVALID", 403));
        mockMvc.perform(post("/api/v1/transactions").cookie(session, csrf).header(CSRF_HEADER, "forged-value")
                        .contentType(MediaType.APPLICATION_JSON).content(transactionJson("10", "EUR")))
                .andExpect(errorBody("CSRF_TOKEN_INVALID", 403));
        // A non-Bearer Authorization header skips the CSRF check, so it must also stop the cookie from authenticating.
        mockMvc.perform(post("/api/v1/transactions").cookie(session).header("Authorization", "Basic eDp5")
                        .contentType(MediaType.APPLICATION_JSON).content(transactionJson("10", "EUR")))
                .andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isZero();

        mockMvc.perform(post("/api/v1/transactions").cookie(session, csrf).header(CSRF_HEADER, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content(transactionJson("10", "EUR")))
                .andExpect(status().isCreated());
    }

    @Test
    void passwordChangeThroughTheCookieIsCsrfProtectedToo() throws Exception {
        String body = "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"a-much-better-passphrase\"}";
        mockMvc.perform(put("/api/v1/users/me/password").cookie(session).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(errorBody("CSRF_TOKEN_INVALID", 403));
        mockMvc.perform(put("/api/v1/users/me/password").cookie(session, csrf).header(CSRF_HEADER, csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
    }

    @Test
    void bearerClientsNeedNoCsrfTokenAndGetNoCookies() throws Exception {
        TestUser apiClient = registerAndLogin("api-client@example.com");
        createTransaction(apiClient, transactionJson("10", "EUR"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Set-Cookie"));
        // A stale cookie next to a Bearer header does not change that: the header wins.
        mockMvc.perform(post("/api/v1/transactions").cookie(session).header("Authorization", apiClient.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(transactionJson("11", "EUR")))
                .andExpect(status().isCreated());
    }

    @Test
    void logoutDeletesTheSessionCookie() throws Exception {
        Cookie cleared = mockMvc.perform(post("/api/v1/auth/logout").cookie(session))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie(SessionCookies.NAME);
        assertThat(cleared).isNotNull();
        assertThat(cleared.getValue()).isEmpty();
        assertThat(cleared.getMaxAge()).isZero();
        assertThat(cleared.isHttpOnly()).isTrue();

        // Logging out without a session is harmless.
        mockMvc.perform(post("/api/v1/auth/logout")).andExpect(status().isNoContent());
    }

    @Test
    void anExpiredOrForgedCookieDoesNotBlockLoggingInAgain() throws Exception {
        Cookie stale = new Cookie(SessionCookies.NAME, "expired.or.forged");
        mockMvc.perform(get("/api/v1/users/me").cookie(stale)).andExpect(errorBody("UNAUTHORIZED", 401));
        mockMvc.perform(post("/api/v1/auth/login").cookie(stale).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(EMAIL, PASSWORD))).andExpect(status().isOk());
    }

    @Test
    void currenciesComeFromTheSameAllowlistTheValidatorUses() throws Exception {
        var currencies = json(mockMvc.perform(get("/api/v1/currencies").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(IsoCurrencyValidator.supportedCodes().size())))
                .andExpect(jsonPath("$[0].code").value("AED")));
        Map<String, Integer> minorUnits = new HashMap<>();
        currencies.forEach(currency -> minorUnits.put(currency.get("code").asString(), currency.get("minorUnits").asInt()));
        assertThat(minorUnits).containsEntry("EUR", 2).containsEntry("JPY", 0).containsEntry("KWD", 3)
                .containsEntry("CLF", 4).doesNotContainKey("DEM");
        mockMvc.perform(get("/api/v1/currencies")).andExpect(errorBody("UNAUTHORIZED", 401));
    }
}
