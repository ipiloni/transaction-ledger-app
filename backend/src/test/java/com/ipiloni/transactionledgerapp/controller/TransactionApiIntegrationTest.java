package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionApiIntegrationTest extends AbstractIntegrationTest {

    private TestUser user;

    @BeforeEach
    void setUpUser() throws Exception {
        user = registerAndLogin("owner@example.com");
    }

    private long transactionCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class);
    }

    private static String body(String direction, String amount, String currency, String description, String iban) {
        return "{\"direction\":" + direction + ",\"amount\":" + amount + ",\"currency\":" + currency
                + ",\"description\":" + description + ",\"counterpartyIban\":" + iban + "}";
    }

    // ---------------------------------------------------------------- creation

    @Test
    void createReturns201WithLocationAndNormalizedValues() throws Exception {
        String raw = createTransaction(user, body("\"DEBIT\"", "1250.5", "\" eur \"",
                "\"  Monthly rent payment  \"", "\" de89 3704 0044 0532 0130 00 \""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/transactions/")))
                .andExpect(jsonPath("$.amount").value(1250.50))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.description").value("Monthly rent payment"))
                .andExpect(jsonPath("$.counterpartyIban").value(VALID_IBAN))
                .andExpect(jsonPath("$.direction").value("DEBIT"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.idempotencyKey").doesNotExist())
                .andExpect(jsonPath("$.counterpartyName").isEmpty())
                .andExpect(jsonPath("$.length()").value(8))
                .andReturn().getResponse().getContentAsString();
        assertThat(raw).contains("\"amount\":1250.50,");
        JsonNode created = jsonMapper.readTree(raw);

        String id = created.get("id").asString();
        assertThat(jdbcTemplate.queryForObject("SELECT user_id FROM transactions WHERE id = ?::uuid", UUID.class, id))
                .isEqualTo(user.id());
        mockMvc.perform(get("/api/v1/transactions/" + id).header("Authorization", user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(1250.50))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @ParameterizedTest(name = "{0} {1} is stored as {2}")
    @CsvSource({
            "0.01,      EUR, 0.01",
            "10.500,    EUR, 10.50",
            "1E+3,      EUR, 1000.00",
            "1.5e2,     EUR, 150.00",
            "1000,      JPY, 1000",
            "1.234,     KWD, 1.234",
            "0.0001,    CLF, 0.0001",
            "999999999999999.99, EUR, 999999999999999.99"})
    void acceptedAmountsAreKeptExact(String amount, String currency, String expected) throws Exception {
        String response = createTransaction(user, transactionJson(amount, currency))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        // Asserted on the raw JSON: a generic JSON tree would parse the number as a double.
        assertThat(response).contains("\"amount\":" + expected + ",");
    }

    @ParameterizedTest(name = "amount {0}")
    @ValueSource(strings = {"0", "0.00", "-1", "-0.01", "null", "1000000000000000", "1e400", "0.001", "1.00001"})
    void invalidAmountsAreRejected(String amount) throws Exception {
        createTransaction(user, transactionJson(amount, "EUR"))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(containsString("amount")));
        assertThat(transactionCount()).isZero();
    }

    @Test
    void decimalsBeyondCurrencyMinorUnitsAreRejectedNotRounded() throws Exception {
        createTransaction(user, transactionJson("100.5", "JPY"))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value("amount: must have at most 0 decimal places for JPY"));
        assertThat(transactionCount()).isZero();
    }

    @ParameterizedTest(name = "amount as {0}")
    @ValueSource(strings = {"\"100\"", "true", "[1]", "{\"value\":1}", "\"\""})
    void amountWithWrongJsonTypeIsMalformed(String amount) throws Exception {
        createTransaction(user, transactionJson(amount, "EUR"))
                .andExpect(errorBody("MALFORMED_REQUEST", 400))
                .andExpect(jsonPath("$.message").value(containsString("amount")));
    }

    @ParameterizedTest(name = "currency {0}")
    @ValueSource(strings = {"\"DEM\"", "\"FRF\"", "\"XYZ\"", "\"EU\"", "\"EURO\"", "\"\"", "\"   \"", "null", "\"XAU\"", "\"XXX\"", "\"E1R\"", "\"€\""})
    void invalidCurrenciesAreRejected(String currency) throws Exception {
        createTransaction(user, body("\"DEBIT\"", "1", currency, "\"x\"", "\"" + VALID_IBAN + "\""))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(containsString("currency")));
    }

    @ParameterizedTest(name = "currency {0}")
    @ValueSource(strings = {"\"usd\"", "\" GBP \"", "\"chf\""})
    void currencyIsTrimmedAndUpperCased(String currency) throws Exception {
        createTransaction(user, body("\"DEBIT\"", "1", currency, "\"x\"", "\"" + VALID_IBAN + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value(currency.replace("\"", "").strip().toUpperCase()));
    }

    @ParameterizedTest(name = "iban {0}")
    @ValueSource(strings = {
            "\"89370400440532013000\"",          // missing country code
            "\"DE8937040044053201300!\"",        // invalid character
            "\"DE89 3704\"",                     // too short
            "\"DE893704004405320130001234567890123\"", // too long (35)
            "\"DE88370400440532013000\"",        // wrong check digits
            "\"\"", "\"  \"", "null"})
    void invalidIbansAreRejected(String iban) throws Exception {
        createTransaction(user, body("\"DEBIT\"", "1", "\"EUR\"", "\"x\"", iban))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(containsString("counterpartyIban")));
    }

    @Test
    void ibanIsNormalized() throws Exception {
        createTransaction(user, body("\"CREDIT\"", "1", "\"EUR\"", "\"x\"", "\"  gb82 west 1234 5698 7654 32 \""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.counterpartyIban").value("GB82WEST12345698765432"));
    }

    @ParameterizedTest(name = "description {0}")
    @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"line\\nbreak\"", "\"nul\\u0000byte\"", "\"tab\\tchar\""})
    void invalidDescriptionsAreRejected(String description) throws Exception {
        createTransaction(user, body("\"DEBIT\"", "1", "\"EUR\"", description, "\"" + VALID_IBAN + "\""))
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(containsString("description")));
    }

    @Test
    void descriptionLengthBoundary() throws Exception {
        createTransaction(user, body("\"DEBIT\"", "1", "\"EUR\"", "\"" + "a".repeat(255) + "\"", "\"" + VALID_IBAN + "\""))
                .andExpect(status().isCreated());
        createTransaction(user, body("\"DEBIT\"", "1", "\"EUR\"", "\"" + "a".repeat(256) + "\"", "\"" + VALID_IBAN + "\""))
                .andExpect(errorBody("VALIDATION_FAILED", 400));
    }

    @ParameterizedTest(name = "description {0}")
    @ValueSource(strings = {"Café ☕ – 東京 🙂", "50% off! #1 (a+b)=c; 'quoted' & <tag>", "'; DROP TABLE transactions;--",
            "' OR '1'='1"})
    void unicodeSpecialCharactersAndSqlPayloadsAreStoredVerbatim(String description) throws Exception {
        String escaped = description.replace("\\", "\\\\").replace("\"", "\\\"");
        createTransaction(user, body("\"DEBIT\"", "1", "\"EUR\"", "\"" + escaped + "\"", "\"" + VALID_IBAN + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(description));
        assertThat(jdbcTemplate.queryForObject("SELECT to_regclass('transactions')::text", String.class))
                .isEqualTo("transactions");
        listTransactions(user, "").andExpect(jsonPath("$.totalElements").value(1));
    }

    @ParameterizedTest(name = "direction {0}")
    @ValueSource(strings = {"null", "\"REFUND\"", "\"debit\"", "1"})
    void invalidDirectionsAreRejected(String direction) throws Exception {
        createTransaction(user, body(direction, "1", "\"EUR\"", "\"x\"", "\"" + VALID_IBAN + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("direction")));
    }

    @ParameterizedTest(name = "body {0}")
    @ValueSource(strings = {"", "{", "not json", "[]", "{\"direction\":\"DEBIT\"} trailing",
            "{\"direction\":\"DEBIT\",\"amount\":1,\"currency\":\"EUR\",\"description\":\"x\",\"counterpartyIban\":\"DE89370400440532013000\",\"unexpected\":1}"})
    void malformedBodiesAreRejected(String body) throws Exception {
        createTransaction(user, body).andExpect(errorBody("MALFORMED_REQUEST", 400));
        assertThat(transactionCount()).isZero();
    }

    @Test
    void missingFieldsAreAllReported() throws Exception {
        createTransaction(user, "{}")
                .andExpect(errorBody("VALIDATION_FAILED", 400))
                .andExpect(jsonPath("$.message").value(
                        "amount: must not be null; counterpartyIban: must not be blank; currency: must not be blank; "
                                + "description: must not be blank; direction: must not be null"));
    }

    @Test
    void deeplyNestedOrHugePayloadsAreRejected() throws Exception {
        createTransaction(user, "{\"a\":".repeat(20) + "1" + "}".repeat(20)).andExpect(errorBody("MALFORMED_REQUEST", 400));
        createTransaction(user, "{\"description\":\"" + "a".repeat(20_000) + "\"}")
                .andExpect(errorBody("PAYLOAD_TOO_LARGE", 413));
    }

    @Test
    void wrongContentTypeAndMethodAreRejected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions").header("Authorization", user.bearer())
                        .contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(errorBody("UNSUPPORTED_MEDIA_TYPE", 415));
        mockMvc.perform(delete("/api/v1/transactions").header("Authorization", user.bearer()))
                .andExpect(errorBody("METHOD_NOT_ALLOWED", 405));
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", user.bearer())
                        .accept(MediaType.APPLICATION_XML))
                .andExpect(errorBody("NOT_ACCEPTABLE", 406));
        mockMvc.perform(get("/api/v1/unknown").header("Authorization", user.bearer()))
                .andExpect(errorBody("RESOURCE_NOT_FOUND", 404));
    }

    // ------------------------------------------------------------ idempotency

    @Test
    void idempotentRetryReturnsTheOriginalWithoutDuplicating() throws Exception {
        String first = json(createWithKey("retry-key-0001", transactionJson("10.00", "EUR"))
                .andExpect(status().isCreated())).get("id").asString();

        createWithKey("retry-key-0001", transactionJson("10", "eur"))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(first));
        assertThat(transactionCount()).isEqualTo(1);
    }

    @Test
    void retryWithTheSameTextInAnotherUnicodeEncodingIsAReplayNotAConflict() throws Exception {
        String composed = "{\"direction\":\"DEBIT\",\"amount\":10,\"currency\":\"EUR\",\"description\":\"Café\","
                + "\"counterpartyIban\":\"" + VALID_IBAN + "\"}";
        String decomposed = composed.replace("Café", "Café");
        String first = json(createWithKey("unicode-key-01", composed).andExpect(status().isCreated())).get("id").asString();

        createWithKey("unicode-key-01", decomposed)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(first));
        assertThat(jdbcTemplate.queryForObject("SELECT description FROM transactions", String.class)).isEqualTo("Café");
        assertThat(jdbcTemplate.queryForObject("SELECT octet_length(description) FROM transactions", Integer.class))
                .isEqualTo(5); // NFC: é stored as one 2-byte code point, not e + 2-byte combining accent
    }

    @Test
    void reusingAKeyWithADifferentPayloadIsRejected() throws Exception {
        createWithKey("reuse-key-0001", transactionJson("10", "EUR")).andExpect(status().isCreated());
        createWithKey("reuse-key-0001", transactionJson("11", "EUR")).andExpect(errorBody("IDEMPOTENCY_KEY_REUSED", 422));
        assertThat(transactionCount()).isEqualTo(1);
    }

    @ParameterizedTest(name = "key {0}")
    @ValueSource(strings = {"short", "has space in it", "semi;colon-key", "' OR 1=1 --"})
    void invalidIdempotencyKeysAreRejected(String key) throws Exception {
        createWithKey(key, transactionJson("10", "EUR"))
                .andExpect(errorBody("INVALID_PARAMETER", 400))
                .andExpect(jsonPath("$.message").value(containsString("idempotencyKey")));
    }

    private org.springframework.test.web.servlet.ResultActions createWithKey(String key, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/transactions").header("Authorization", user.bearer())
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // ----------------------------------------------------------- get by id

    @Test
    void getByIdHandlesUnknownAndMalformedIds() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/" + UUID.randomUUID()).header("Authorization", user.bearer()))
                .andExpect(errorBody("TRANSACTION_NOT_FOUND", 404));
        mockMvc.perform(get("/api/v1/transactions/not-a-uuid").header("Authorization", user.bearer()))
                .andExpect(errorBody("INVALID_PARAMETER", 400));
        mockMvc.perform(get("/api/v1/transactions/1' OR '1'='1").header("Authorization", user.bearer()))
                .andExpect(errorBody("INVALID_PARAMETER", 400));
        // Rejected by the HTTP firewall before MVC: still the uniform error body.
        mockMvc.perform(get("/api/v1/transactions/..%2F..%2Fusers").header("Authorization", user.bearer()))
                .andExpect(errorBody("MALFORMED_REQUEST", 400));
    }

    // ----------------------------------------------------------- history

    @Test
    void emptyHistory() throws Exception {
        listTransactions(user, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void defaultOrderIsMostRecentFirst() throws Exception {
        UUID older = insertTransaction(user.id(), "1", Instant.parse("2026-01-01T00:00:00Z"));
        UUID newer = insertTransaction(user.id(), "2", Instant.parse("2026-02-01T00:00:00Z"));
        listTransactions(user, "")
                .andExpect(jsonPath("$.content[0].id").value(newer.toString()))
                .andExpect(jsonPath("$.content[1].id").value(older.toString()));
        listTransactions(user, "?sort=createdAt,asc").andExpect(jsonPath("$.content[0].id").value(older.toString()));
        listTransactions(user, "?sort=amount,desc").andExpect(jsonPath("$.content[0].id").value(newer.toString()));
        listTransactions(user, "?sort=AMOUNT,ASC").andExpect(jsonPath("$.content[0].id").value(older.toString()));
    }

    @Test
    void paginationFirstLastAndBeyond() throws Exception {
        for (int i = 0; i < 5; i++) {
            insertTransaction(user.id(), "1", Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i));
        }
        listTransactions(user, "?page=0&size=2")
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));
        listTransactions(user, "?page=2&size=2")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.last").value(true));
        listTransactions(user, "?page=50&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(5));
        listTransactions(user, "?size=100").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));
        listTransactions(user, "?size=1").andExpect(jsonPath("$.content.length()").value(1));
    }

    @ParameterizedTest(name = "query {0}")
    @ValueSource(strings = {"?page=-1", "?size=0", "?size=-5", "?size=101", "?size=abc", "?page=1.5",
            "?sort=password,asc", "?sort=createdAt", "?sort=createdAt,sideways", "?sort=id;DROP TABLE users",
            "?from=yesterday", "?to=2026-13-01T00:00:00Z", "?from=2026-01-01", "?page=99999999999",
            "?to=-5000-01-01T00:00:00Z"})
    void invalidQueryParametersAreRejected(String query) throws Exception {
        listTransactions(user, query).andExpect(errorBody("INVALID_PARAMETER", 400));
    }

    @Test
    void dateRangeFilteringWithInclusiveBoundaries() throws Exception {
        insertTransaction(user.id(), "1", Instant.parse("2025-12-31T23:59:59Z"));
        UUID start = insertTransaction(user.id(), "2", Instant.parse("2026-01-01T00:00:00Z"));
        UUID end = insertTransaction(user.id(), "3", Instant.parse("2026-01-31T23:59:59Z"));
        insertTransaction(user.id(), "4", Instant.parse("2026-02-01T00:00:00Z"));

        listTransactions(user, "?from=2026-01-01T00:00:00Z&to=2026-01-31T23:59:59Z")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(end.toString()))
                .andExpect(jsonPath("$.content[1].id").value(start.toString()));
        listTransactions(user, "?from=2026-01-01T00:00:00Z").andExpect(jsonPath("$.totalElements").value(3));
        listTransactions(user, "?to=2026-01-01T00:00:00Z").andExpect(jsonPath("$.totalElements").value(2));
        listTransactions(user, "?from=2026-01-01T00:00:00Z&to=2026-01-01T00:00:00Z")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(start.toString()));
        listTransactions(user, "?from=2030-01-01T00:00:00Z").andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void offsetsAreConvertedToUtc() throws Exception {
        UUID tx = insertTransaction(user.id(), "1", Instant.parse("2026-01-01T00:00:00Z"));
        // 01:00+01:00 is exactly 00:00Z: inclusive on both ends.
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", user.bearer())
                        .param("from", "2026-01-01T01:00:00+01:00").param("to", "2026-01-01T01:00:00+01:00"))
                .andExpect(jsonPath("$.content[0].id").value(tx.toString()));
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", user.bearer())
                        .param("from", "2025-12-31T19:00:01-05:00"))
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"from, +100000-01-01T00:00:00Z", "to, +294277-01-01T00:00:00Z", "to, -5000-01-01T00:00:00Z",
            "from, 0000-12-31T23:59:59Z"})
    void datesOutsideTheStorableRangeAreRejectedNotFailed(String name, String value) throws Exception {
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", user.bearer()).param(name, value))
                .andExpect(errorBody("INVALID_PARAMETER", 400))
                .andExpect(jsonPath("$.message").value(containsString(name + ": must be between")));
    }

    @Test
    void fromAfterToIsRejected() throws Exception {
        listTransactions(user, "?from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z")
                .andExpect(errorBody("INVALID_DATE_RANGE", 400));
    }

    @Test
    void responseTimestampsAreUtc() throws Exception {
        insertTransaction(user.id(), "1", Instant.parse("2026-06-15T10:30:00.123456Z"));
        listTransactions(user, "").andExpect(jsonPath("$.content[0].createdAt").value(endsWith("Z")))
                .andExpect(jsonPath("$.content[0].createdAt").value("2026-06-15T10:30:00.123456Z"));
    }
}
