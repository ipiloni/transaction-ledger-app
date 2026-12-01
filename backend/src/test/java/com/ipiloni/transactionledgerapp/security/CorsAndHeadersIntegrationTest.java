package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** CORS policy (allowed origin from application-test defaults: http://localhost:5173) and security headers. */
class CorsAndHeadersIntegrationTest extends AbstractIntegrationTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final String EVIL_ORIGIN = "https://evil.example";

    private TestUser user;

    @BeforeEach
    void setUpUser() throws Exception {
        user = registerAndLogin("cors@example.com");
    }

    private ResultActions preflight(String origin, String method, String headers) throws Exception {
        return mockMvc.perform(options("/api/v1/transactions")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", headers));
    }

    // ------------------------------------------------------------------ CORS

    @Test
    void preflightFromTheFrontendOriginIsAllowed() throws Exception {
        preflight(ALLOWED_ORIGIN, "POST", "authorization,content-type,idempotency-key,x-request-id")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("idempotency-key")))
                .andExpect(header().string("Access-Control-Max-Age", "3600"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }

    @Test
    void preflightForAPasswordChangeWithTheCsrfHeaderIsAllowed() throws Exception {
        preflight(ALLOWED_ORIGIN, "PUT", "content-type,x-xsrf-token")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("PUT")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("x-xsrf-token")));
    }

    @Test
    void preflightFromAnUnknownOriginIsRejectedWithTheUniformBody() throws Exception {
        preflight(EVIL_ORIGIN, "POST", "authorization,content-type")
                .andExpect(errorBody("CORS_ORIGIN_NOT_ALLOWED", 403))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void disallowedMethodsAndHeadersAreRejected() throws Exception {
        preflight(ALLOWED_ORIGIN, "DELETE", "authorization").andExpect(errorBody("CORS_ORIGIN_NOT_ALLOWED", 403));
        preflight(ALLOWED_ORIGIN, "POST", "x-custom-header").andExpect(errorBody("CORS_ORIGIN_NOT_ALLOWED", 403));
    }

    @Test
    void actualRequestFromTheFrontendExposesTheHeadersItNeeds() throws Exception {
        mockMvc.perform(post("/api/v1/transactions").header("Origin", ALLOWED_ORIGIN)
                        .header("Authorization", user.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("10", "EUR")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Location")))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Idempotent-Replayed")))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("X-Request-Id")))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Retry-After")));
    }

    @Test
    void actualRequestFromAnUnknownOriginIsRejectedBeforeReachingTheApi() throws Exception {
        mockMvc.perform(post("/api/v1/transactions").header("Origin", EVIL_ORIGIN)
                        .header("Authorization", user.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("10", "EUR")))
                .andExpect(errorBody("CORS_ORIGIN_NOT_ALLOWED", 403));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isZero();
    }

    @Test
    void requestsWithoutAnOriginAreUnaffected() throws Exception {
        listTransactions(user, "")
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    // -------------------------------------------------------------- headers

    private static ResultMatcher apiSecurityHeaders() {
        return result -> {
            header().string("X-Content-Type-Options", "nosniff").match(result);
            header().string("X-Frame-Options", "DENY").match(result);
            header().string("Cache-Control", containsString("no-store")).match(result);
            header().string("Referrer-Policy", "no-referrer").match(result);
            header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'").match(result);
            header().exists("X-Request-Id").match(result);
        };
    }

    @Test
    void successfulAndFailedApiResponsesCarryTheSecurityHeaders() throws Exception {
        listTransactions(user, "").andExpect(status().isOk()).andExpect(apiSecurityHeaders());
        mockMvc.perform(get("/api/v1/transactions")).andExpect(status().isUnauthorized()).andExpect(apiSecurityHeaders());
        listTransactions(user, "?size=0").andExpect(status().isBadRequest()).andExpect(apiSecurityHeaders());
        mockMvc.perform(get("/api/v1/unknown").header("Authorization", user.bearer()))
                .andExpect(status().isNotFound()).andExpect(apiSecurityHeaders());
    }

    @Test
    void errorsWrittenBeforeSpringSecurityStillDisableSniffingAndCaching() throws Exception {
        mockMvc.perform(post("/api/v1/transactions").header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"" + "a".repeat(20_000) + "\"}"))
                .andExpect(errorBody("PAYLOAD_TOO_LARGE", 413))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void hstsIsOnlySentOverHttps() throws Exception {
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", user.bearer()).secure(true))
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")))
                .andExpect(header().string("Strict-Transport-Security", containsString("includeSubDomains")));
        listTransactions(user, "").andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    @Test
    void swaggerUiIsNotBrokenByTheApiContentSecurityPolicy() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", not(containsString("default-src 'none'"))));
    }
}
