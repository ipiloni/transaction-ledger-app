package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiIntegrationTest extends AbstractIntegrationTest {

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void registerNormalizesEmailHashesPasswordAndNeverReturnsIt() throws Exception {
        register(registration("  Jane.Doe@Example.COM ", PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.email").value("jane.doe@example.com"))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString(PASSWORD))));

        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class,
                "jane.doe@example.com");
        assertThat(hash).startsWith("$2").doesNotContain(PASSWORD).hasSize(60);
    }

    @Test
    void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
        register(registration("dup@example.com", PASSWORD)).andExpect(status().isCreated());
        register(registration("DUP@example.com", PASSWORD)).andExpect(errorBody("EMAIL_ALREADY_REGISTERED", 409));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"password\":\"correct-horse-battery\"}",
            "{\"email\":\"\",\"password\":\"correct-horse-battery\"}",
            "{\"email\":\"not-an-email\",\"password\":\"correct-horse-battery\"}",
            "{\"email\":\"a@b\",\"password\":\"correct-horse-battery\"}",
            "{\"email\":\"jane@example.com\"}",
            "{\"email\":\"jane@example.com\",\"password\":\"short\"}",
            "{\"email\":\"jane@example.com\",\"password\":\"            \"}",
            "{\"email\":\"jane@example.com\",\"password\":\"has-a-newline\\nin-it\"}"})
    void invalidRegistrationsAreRejected(String body) throws Exception {
        register(body).andExpect(errorBody("VALIDATION_FAILED", 400));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    }

    @Test
    void passwordLongerThan72Bytes() throws Exception {
        // 30 characters but 90 bytes in UTF-8: passes the size check, fails the BCrypt byte limit.
        String multiByte = "€".repeat(30);
        register(registration("bytes@example.com", multiByte))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(containsString("72 bytes")));
        register(registration("chars@example.com", "a".repeat(73))).andExpect(errorBody("VALIDATION_FAILED", 400));
    }

    @Test
    void passwordOfExactly72CharactersIsAccepted() throws Exception {
        register(registration("max@example.com", "a".repeat(72))).andExpect(status().isCreated());
        login(credentials("max@example.com", "a".repeat(72))).andExpect(status().isOk());
    }

    @Test
    void loginReturnsABearerTokenThatAuthenticatesTheUser() throws Exception {
        TestUser user = registerAndLogin("login@example.com");

        login(credentials("LOGIN@example.com", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isString());
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id().toString()))
                .andExpect(jsonPath("$.email").value("login@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void passwordTypedWithAnotherUnicodeEncodingStillLogsIn() throws Exception {
        register(registration("unicode@example.com", "contraseña-segura")).andExpect(status().isCreated());

        login(credentials("unicode@example.com", "contraseña-segura")).andExpect(status().isOk());
        login(credentials("unicode@example.com", "contraseña-segura")).andExpect(status().isOk());
    }

    @Test
    void wrongPasswordAndUnknownEmailAreIndistinguishable() throws Exception {
        registerAndLogin("known@example.com");
        String wrongPassword = login(credentials("known@example.com", "wrong-password-123"))
                .andExpect(errorBody("INVALID_CREDENTIALS", 401))
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = login(credentials("nobody@example.com", "wrong-password-123"))
                .andExpect(errorBody("INVALID_CREDENTIALS", 401))
                .andReturn().getResponse().getContentAsString();
        assertThat(wrongPassword.replaceAll("\"timestamp\":\"[^\"]+\"", ""))
                .isEqualTo(unknownEmail.replaceAll("\"timestamp\":\"[^\"]+\"", ""));
    }

    @Test
    void loginWithOverlongMultiByteSecretFailsAsInvalidCredentials() throws Exception {
        registerAndLogin("long@example.com");
        login(credentials("long@example.com", "€".repeat(30))).andExpect(errorBody("INVALID_CREDENTIALS", 401));
    }

    @Test
    void loginRequiresBothFields() throws Exception {
        login("{\"email\":\"x@example.com\"}").andExpect(errorBody("VALIDATION_FAILED", 400));
        login("{\"password\":\"whatever-password\"}").andExpect(errorBody("VALIDATION_FAILED", 400));
    }

    @Test
    void authEndpointsDoNotCreateSessions() throws Exception {
        registerAndLogin("session@example.com");
        // Stateless: the only cookies are the self-contained token and the CSRF token, never a server session.
        var result = login(credentials("session@example.com", PASSWORD)).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getHeaders("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("JSESSIONID"));
    }

    @Test
    void authEndpointsOnlyAcceptJson() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(errorBody("UNSUPPORTED_MEDIA_TYPE", 415));
        mockMvc.perform(get("/api/v1/auth/login")).andExpect(errorBody("UNAUTHORIZED", 401));
    }
}
