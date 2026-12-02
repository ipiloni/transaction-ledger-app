package com.ipiloni.transactionledgerapp.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Shared helpers for tests that run against the real application and database. */
@IntegrationTest
public abstract class AbstractIntegrationTest {

    public static final String PASSWORD = "correct-horse-battery";
    public static final String VALID_IBAN = "DE89370400440532013000";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected JsonMapper jsonMapper;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE transactions, recipients, users");
    }

    /** A registered user with a valid token. */
    public record TestUser(UUID id, String email, String token) {
        public String bearer() {
            return "Bearer " + token;
        }
    }

    protected TestUser registerAndLogin(String email) throws Exception {
        JsonNode registered = json(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(email, PASSWORD)))
                .andExpect(status().isCreated()));
        JsonNode login = json(mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isOk()));
        return new TestUser(UUID.fromString(registered.get("id").asString()), email,
                login.get("accessToken").asString());
    }

    /** Registration body: a holder name plus the credentials. */
    protected static String registration(String email, String password) {
        return "{\"fullName\":\"Jane Doe\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    protected static String credentials(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    protected static String transactionJson(String amount, String currency) {
        return "{\"direction\":\"DEBIT\",\"amount\":" + amount + ",\"currency\":\"" + currency
                + "\",\"description\":\"Monthly rent payment\",\"counterpartyIban\":\"" + VALID_IBAN + "\"}";
    }

    protected ResultActions createTransaction(TestUser user, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    protected ResultActions listTransactions(TestUser user, String query) throws Exception {
        return mockMvc.perform(get("/api/v1/transactions" + query).header("Authorization", user.bearer()));
    }

    /** Inserts a row directly so tests control created_at precisely. */
    protected UUID insertTransaction(UUID userId, String amount, Instant createdAt) {
        UUID id = UUID.randomUUID();
        insertTransaction(id, userId, amount, createdAt);
        return id;
    }

    protected void insertTransaction(UUID id, UUID userId, String amount, Instant createdAt) {
        jdbcTemplate.update("""
                        INSERT INTO transactions (id, user_id, direction, amount, currency, description,
                                                  counterparty_iban, created_at)
                        VALUES (?, ?, 'CREDIT', ?, 'EUR', 'Seeded', ?, ?)""",
                id, userId, new BigDecimal(amount), VALID_IBAN, Timestamp.from(createdAt));
    }

    protected JsonNode json(ResultActions actions) throws Exception {
        return jsonMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    /**
     * Every error body has exactly code, statusCode, message and timestamp, plus {@code errors} when it is
     * about specific fields: each entry is exactly a field and a message, and the message lists them all.
     */
    protected static ResultMatcher errorBody(String code, int status) {
        return result -> {
            status().is(status).match(result);
            jsonPath("$.code").value(code).match(result);
            jsonPath("$.statusCode").value(status).match(result);
            jsonPath("$.message").isString().match(result);
            jsonPath("$.timestamp").isString().match(result);
            JsonNode body = ERROR_READER.readTree(result.getResponse().getContentAsString());
            JsonNode errors = body.get("errors");
            assertThat(body.size()).isEqualTo(errors == null ? 4 : 5);
            if (errors != null) {
                assertThat(errors.isArray() && !errors.isEmpty()).isTrue();
                List<String> texts = new ArrayList<>();
                for (JsonNode error : errors) {
                    assertThat(error.size()).isEqualTo(2);
                    texts.add(error.get("field").asString() + ": " + error.get("message").asString());
                }
                assertThat(body.get("message").asString()).isEqualTo(String.join("; ", texts));
            }
        };
    }

    private static final JsonMapper ERROR_READER = JsonMapper.builder().build();
}
