package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.security.SessionCookies;
import com.ipiloni.transactionledgerapp.service.TransactionService;
import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import com.ipiloni.transactionledgerapp.support.SqlCapture;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /transactions/export: the same filters and ownership as the history, as one complete CSV file. */
class TransactionExportIntegrationTest extends AbstractIntegrationTest {

    private static final String EXPORT = "/api/v1/transactions/export";
    private static final String CSV_ACCEPT = "text/csv, application/json";

    private TestUser user;

    @BeforeEach
    void setUpUser() throws Exception {
        user = registerAndLogin("exporter@example.com");
    }

    private ResultActions export(TestUser who, String query) throws Exception {
        return mockMvc.perform(get(EXPORT + query).header("Authorization", who.bearer()).header("Accept", CSV_ACCEPT));
    }

    /** The data lines of a CSV body (header and BOM removed). */
    private static List<String> lines(ResultActions result) throws Exception {
        String body = new String(result.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(body).startsWith("﻿date,direction,amount,signed_amount,");
        assertThat(body).endsWith("\r\n");
        List<String> all = Arrays.asList(body.split("\r\n"));
        return all.subList(1, all.size());
    }

    private void record(String direction, String amount, String currency, String description) throws Exception {
        createTransaction(user, "{\"direction\":\"" + direction + "\",\"amount\":" + amount + ",\"currency\":\"" + currency
                + "\",\"description\":\"" + description + "\",\"counterpartyIban\":\"" + VALID_IBAN + "\"}")
                .andExpect(status().isCreated());
    }

    @Test
    void exportsEveryPageAsAnAttachedUtf8CsvThatIsNeverCached() throws Exception {
        for (int i = 0; i < 25; i++) {
            insertTransaction(user.id(), String.valueOf(i + 1), Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i));
        }
        ResultActions result = export(user, "")
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"ledger-transactions.csv\""))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        List<String> rows = lines(result);
        assertThat(rows).hasSize(25); // more than one history page (20), all in one file
        assertThat(rows.getFirst()).startsWith("2026-01-01T00:00:24Z,CREDIT,25.00,25.00,EUR,Seeded,");
    }

    @Test
    void readsTheWholeFileInOneQueryWithoutCountingOrPaging() throws Exception {
        for (int i = 0; i < 25; i++) {
            insertTransaction(user.id(), "1", Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i));
        }
        List<String> sql = SqlCapture.during(() -> export(user, "?direction=CREDIT").andExpect(status().isOk()));

        assertThat(sql).filteredOn(statement -> statement.contains(" transactions "))
                .singleElement().asString()
                .doesNotContain("count(")
                .doesNotContain("offset");
    }

    @Test
    void honoursTheSameFiltersAndOrderAsTheHistory() throws Exception {
        record("DEBIT", "10.00", "EUR", "Coffee");
        record("CREDIT", "2850.00", "EUR", "Salary");
        record("DEBIT", "9800", "JPY", "Train");

        assertThat(lines(export(user, "?direction=CREDIT"))).singleElement().asString().contains(",CREDIT,2850.00,2850.00,EUR,Salary,");
        assertThat(lines(export(user, "?direction=DEBIT&sort=amount,asc")))
                .extracting(line -> line.split(",")[3])
                .containsExactly("-10.00", "-9800");
        assertThat(lines(export(user, "?from=2030-01-01T00:00:00Z"))).isEmpty();
    }

    @Test
    void appliesTheDateRangeInclusively() throws Exception {
        insertTransaction(user.id(), "1", Instant.parse("2025-12-31T23:59:59Z"));
        insertTransaction(user.id(), "2", Instant.parse("2026-01-01T00:00:00Z"));
        insertTransaction(user.id(), "3", Instant.parse("2026-01-31T23:59:59Z"));
        insertTransaction(user.id(), "4", Instant.parse("2026-02-01T00:00:00Z"));

        assertThat(lines(export(user, "?from=2026-01-01T00:00:00Z&to=2026-01-31T23:59:59Z")))
                .extracting(line -> line.split(",")[2])
                .containsExactly("3.00", "2.00");
    }

    @Test
    void neverIncludesAnotherUsersTransactions() throws Exception {
        record("DEBIT", "10.00", "EUR", "Mine");
        TestUser other = registerAndLogin("someone-else@example.com");
        createTransaction(other, transactionJson("999", "EUR")).andExpect(status().isCreated());

        assertThat(lines(export(user, ""))).singleElement().asString().contains(",Mine,");
        assertThat(lines(export(other, ""))).singleElement().asString().contains(",999.00,");
    }

    @Test
    void aDescriptionThatLooksLikeAFormulaIsExportedAsText() throws Exception {
        record("DEBIT", "1.00", "EUR", "=HYPERLINK(\\\"http://evil.example\\\",\\\"Refund\\\")");
        record("DEBIT", "2.00", "EUR", "@SUM(A1:A9)");

        assertThat(lines(export(user, "?sort=amount,desc"))) // -1.00 before -2.00
                .extracting(line -> line.split(",", 6)[5])
                .satisfiesExactly(
                        first -> assertThat(first).startsWith("\"'=HYPERLINK(\"\"http://evil.example\"\""),
                        second -> assertThat(second).startsWith("'@SUM(A1:A9)"));
    }

    @Test
    void refusesMoreThanTheLimitInsteadOfCuttingTheFileShort() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO transactions (id, user_id, direction, amount, currency, description, counterparty_iban, created_at)
                SELECT gen_random_uuid(), ?, 'CREDIT', 1, 'EUR', 'Bulk', ?, now() - g * interval '1 second'
                FROM generate_series(1, ?) AS g""", user.id(), VALID_IBAN, TransactionService.MAX_EXPORT_ROWS + 1);

        export(user, "").andExpect(errorBody("EXPORT_TOO_LARGE", 422))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));
        // Narrowing the range under the limit works.
        jdbcTemplate.update("DELETE FROM transactions WHERE id IN (SELECT id FROM transactions LIMIT 1)");
        assertThat(lines(export(user, "").andExpect(status().isOk()))).hasSize(TransactionService.MAX_EXPORT_ROWS);
    }

    @ParameterizedTest(name = "query {0}")
    @ValueSource(strings = {"?from=yesterday", "?direction=IN", "?sort=password,asc", "?to=-5000-01-01T00:00:00Z"})
    void invalidFiltersAreJsonErrorsNotFiles(String query) throws Exception {
        export(user, query).andExpect(errorBody("INVALID_PARAMETER", 400))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));
    }

    @Test
    void anInvertedRangeOrNoTokenAreRefused() throws Exception {
        export(user, "?from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z").andExpect(errorBody("INVALID_DATE_RANGE", 400));
        mockMvc.perform(get(EXPORT).header("Accept", CSV_ACCEPT)).andExpect(errorBody("UNAUTHORIZED", 401));
    }

    @Test
    void errorsAreJsonEvenWhenOnlyCsvIsAccepted() throws Exception {
        mockMvc.perform(get(EXPORT + "?direction=IN").header("Authorization", user.bearer()).header("Accept", "text/csv"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));
    }

    @Test
    void theBrowserSessionCookieIsEnoughForThisRead() throws Exception {
        record("DEBIT", "10.00", "EUR", "Coffee");
        Cookie session = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("exporter@example.com", PASSWORD)))
                .andReturn().getResponse().getCookie(SessionCookies.NAME);

        // A read: no CSRF token needed, and SameSite=Strict keeps the cookie off cross-site requests.
        assertThat(lines(mockMvc.perform(get(EXPORT).cookie(session).header("Accept", CSV_ACCEPT))
                .andExpect(status().isOk()))).hasSize(1);
    }
}
