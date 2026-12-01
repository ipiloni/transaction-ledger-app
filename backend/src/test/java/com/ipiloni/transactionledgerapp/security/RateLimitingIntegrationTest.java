package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rate limits end to end, through the real filter chain, with deliberately tiny budgets.
 * Buckets live for the whole (separate) context, so every test uses its own client IPs and users.
 */
@TestPropertySource(properties = {
        "app.rate-limit.auth-per-minute=3",
        "app.rate-limit.ip-per-minute=5",
        "app.rate-limit.user-per-minute=4"})
class RateLimitingIntegrationTest extends AbstractIntegrationTest {

    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    private static String newIp() {
        int n = NEXT_IP.getAndIncrement();
        return "10.20." + (n / 250) + "." + (n % 250 + 1);
    }

    private static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    /** Registers and logs in from its own IP (2 of the 3 auth requests that IP may make). */
    private String tokenFor(String email) throws Exception {
        String ip = newIp();
        mockMvc.perform(post("/api/v1/auth/register").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                .content(registration(email, PASSWORD))).andExpect(status().isCreated());
        String body = mockMvc.perform(post("/api/v1/auth/login").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(body).get("accessToken").asString();
    }

    @Test
    void loginAttemptsArePerIpAndCutEvenWithTheRightPassword() throws Exception {
        tokenFor("brute@example.com");
        String attacker = newIp();
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(from(attacker)).contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("brute@example.com", "wrong-password-" + i)))
                    .andExpect(errorBody("INVALID_CREDENTIALS", 401));
        }
        mockMvc.perform(post("/api/v1/auth/login").with(from(attacker)).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("brute@example.com", PASSWORD)))
                .andExpect(errorBody("TOO_MANY_REQUESTS", 429))
                .andExpect(header().string("Retry-After", "60"));

        // The legitimate owner, on another IP, is unaffected.
        mockMvc.perform(post("/api/v1/auth/login").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                .content(credentials("brute@example.com", PASSWORD))).andExpect(status().isOk());
    }

    @Test
    void forgedTokensFromOneIpAreCutBeforeTheyAreEvenVerified() throws Exception {
        String attacker = newIp();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/v1/transactions").with(from(attacker))
                            .header("Authorization", "Bearer forged.token." + i))
                    .andExpect(errorBody("UNAUTHORIZED", 401));
        }
        mockMvc.perform(get("/api/v1/transactions").with(from(attacker)).header("Authorization", "Bearer forged.token.x"))
                .andExpect(errorBody("TOO_MANY_REQUESTS", 429))
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void oneTokenSpreadOverManyIpsIsLimitedPerUser() throws Exception {
        String token = tokenFor("spread-" + UUID.randomUUID() + "@example.com");
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(get("/api/v1/transactions").with(from(newIp())).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/transactions").with(from(newIp())).header("Authorization", "Bearer " + token))
                .andExpect(errorBody("TOO_MANY_REQUESTS", 429));

        // Another user from the same kind of fresh IP keeps their own budget.
        String other = tokenFor("other-" + UUID.randomUUID() + "@example.com");
        mockMvc.perform(get("/api/v1/transactions").with(from(newIp())).header("Authorization", "Bearer " + other))
                .andExpect(status().isOk());
    }

    @Test
    void passwordChangeGetsTheStrictCredentialBudget() throws Exception {
        String token = tokenFor("guess-current-" + UUID.randomUUID() + "@example.com");
        String attacker = newIp();
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(put("/api/v1/users/me/password").with(from(attacker))
                            .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"guess-" + i + "-xxxxxx\",\"newPassword\":\"a-much-better-passphrase\"}"))
                    .andExpect(errorBody("CURRENT_PASSWORD_INCORRECT", 400));
        }
        mockMvc.perform(put("/api/v1/users/me/password").with(from(attacker))
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"a-much-better-passphrase\"}"))
                .andExpect(errorBody("TOO_MANY_REQUESTS", 429));
    }

    @Test
    void publicDocsAndHealthAreNeverRateLimited() throws Exception {
        String ip = newIp();
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(get("/actuator/health").with(from(ip))).andExpect(status().isOk());
        }
    }
}
