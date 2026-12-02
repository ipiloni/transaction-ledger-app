package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registration password policy and the password-change flow, end to end. */
class AccountApiIntegrationTest extends AbstractIntegrationTest {

    private static final String NEW_PASSWORD = "a-much-better-passphrase";

    private ResultActions register(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registration(email, password)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, password)));
    }

    private ResultActions changePassword(TestUser user, String current, String next) throws Exception {
        return mockMvc.perform(put("/api/v1/users/me/password").header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    // ------------------------------------------------------------ registration

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"qwerty123456", "QWERTY123456", "1qaz2wsx3edc"})
    void commonPasswordsAreRejectedAtRegistration(String password) throws Exception {
        register("common@example.com", password)
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value("password: is too common, choose another one"));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    }

    @Test
    void passwordContainingTheEmailNameIsRejectedAtRegistration() throws Exception {
        register("maria.lopez@example.com", "maria.lopez-2026!")
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value("password: must not contain your email address"));
    }

    // --------------------------------------------------------- password change

    @Test
    void changingThePasswordSwapsWhichPasswordLogsIn() throws Exception {
        TestUser user = registerAndLogin("change@example.com");

        changePassword(user, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent()).andExpect(content().string(""));

        login(user.email(), PASSWORD).andExpect(errorBody("INVALID_CREDENTIALS", 401));
        login(user.email(), NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void tokensIssuedBeforeTheChangeStayValidUntilTheyExpire() throws Exception {
        TestUser user = registerAndLogin("stays@example.com");
        changePassword(user, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", user.bearer())).andExpect(status().isOk());
    }

    @Test
    void wrongCurrentPasswordIsAnInlineErrorNotALogout() throws Exception {
        TestUser user = registerAndLogin("wrong@example.com");

        changePassword(user, "not-the-password-1", NEW_PASSWORD)
                .andExpect(errorBody("CURRENT_PASSWORD_INCORRECT", 400))
                .andExpect(jsonPath("$.message").value("currentPassword: is incorrect"));
        login(user.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void newPasswordMustDifferFromTheCurrentOne() throws Exception {
        TestUser user = registerAndLogin("same@example.com");
        changePassword(user, PASSWORD, PASSWORD)
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value("newPassword: must be different from the current password"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"qwerty123456", "short", "has\\ncontrol-char-x"})
    void newPasswordFollowsTheRegistrationRules(String next) throws Exception {
        TestUser user = registerAndLogin("rules@example.com");
        changePassword(user, PASSWORD, next)
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(startsWith("newPassword:")));
        login(user.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void newPasswordMustNotContainTheEmailName() throws Exception {
        TestUser user = registerAndLogin("robert@example.com");
        changePassword(user, PASSWORD, "robert-the-builder-1")
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value("newPassword: must not contain your email address"));
    }

    @Test
    void unicodeVariantsOfTheCurrentPasswordAreAccepted() throws Exception {
        register("unicode-change@example.com", "contraseña-segura").andExpect(status().isCreated());
        TestUser user = new TestUser(null, "unicode-change@example.com", json(
                login("unicode-change@example.com", "contraseña-segura")).get("accessToken").asString());

        changePassword(user, "contraseña-segura", NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void missingFieldsAndUnauthenticatedCallsAreRejected() throws Exception {
        TestUser user = registerAndLogin("missing@example.com");
        mockMvc.perform(put("/api/v1/users/me/password").header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(errorBody("VALIDATION_FAILED", 400));
        mockMvc.perform(put("/api/v1/users/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(errorBody("UNAUTHORIZED", 401));
    }
}
