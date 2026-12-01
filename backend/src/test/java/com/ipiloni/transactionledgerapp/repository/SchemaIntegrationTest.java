package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Verifies the schema created by schema.sql: types, constraints, indexes and the query plan. */
class SchemaIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TransactionTemplate transactionTemplate;

    private UUID insertUser(String email) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO users (id, email, password_hash, full_name, created_at) VALUES (?, ?, 'x', 'Jane Doe', now())",
                id, email);
        return id;
    }

    private void insertRaw(UUID userId, String direction, String amount, String currency, String description,
                           String iban) {
        jdbcTemplate.update("""
                        INSERT INTO transactions (id, user_id, direction, amount, currency, description,
                                                  counterparty_iban, created_at)
                        VALUES (?, ?, ?, ?::numeric, ?, ?, ?, now())""",
                UUID.randomUUID(), userId, direction, amount, currency, description, iban);
    }

    @Test
    void columnTypesMatchTheDesign() {
        Map<String, Object> amount = jdbcTemplate.queryForMap("""
                SELECT data_type, numeric_precision, numeric_scale FROM information_schema.columns
                WHERE table_name = 'transactions' AND column_name = 'amount'""");
        assertThat(amount).containsEntry("data_type", "numeric")
                .containsEntry("numeric_precision", 19).containsEntry("numeric_scale", 4);
        String createdAtType = jdbcTemplate.queryForObject("""
                SELECT data_type FROM information_schema.columns
                WHERE table_name = 'transactions' AND column_name = 'created_at'""", String.class);
        assertThat(createdAtType).isEqualTo("timestamp with time zone");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                WHERE table_name = 'transactions' AND column_name = 'user_id'""", String.class)).isEqualTo("NO");
    }

    @Test
    void indexesExist() {
        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'transactions'", String.class);
        assertThat(indexes).anyMatch(def -> def.contains("ix_transactions_user_created")
                && def.contains("(user_id, created_at DESC, id DESC)"));
        assertThat(indexes).anyMatch(def -> def.contains("UNIQUE INDEX ux_transactions_user_idempotency_key")
                && def.contains("WHERE (idempotency_key IS NOT NULL)"));
    }

    @Test
    void historyQueryUsesTheCompositeIndex() {
        UUID userId = insertUser("plan@example.com");
        for (int i = 0; i < 50; i++) {
            insertTransaction(userId, "1.00", Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i));
        }
        jdbcTemplate.execute("ANALYZE transactions");
        String plan = transactionTemplate.execute(status -> {
            // A tiny table would otherwise be sequentially scanned regardless of indexes.
            jdbcTemplate.execute("SET LOCAL enable_seqscan = off");
            return String.join("\n", jdbcTemplate.queryForList("""
                    EXPLAIN SELECT * FROM transactions
                    WHERE user_id = ? AND created_at BETWEEN ? AND ?
                    ORDER BY created_at DESC, id DESC LIMIT 20""", String.class,
                    userId, Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")),
                    Timestamp.from(Instant.parse("2026-01-02T00:00:00Z"))));
        });
        assertThat(plan).contains("ix_transactions_user_created").doesNotContain("Sort");
    }

    @Test
    void emailMustBeUnique() {
        insertUser("same@example.com");
        assertThatThrownBy(() -> insertUser("same@example.com")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void emailMustBeStoredLowerCase() {
        assertThatThrownBy(() -> insertUser("Upper@Example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void transactionRequiresAnExistingUser() {
        assertThatThrownBy(() -> insertRaw(UUID.randomUUID(), "DEBIT", "1", "EUR", "x", VALID_IBAN))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_transactions_user");
    }

    @Test
    void userWithTransactionsCannotBeDeleted() {
        UUID userId = insertUser("owner@example.com");
        insertRaw(userId, "DEBIT", "1", "EUR", "x", VALID_IBAN);
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest(name = "{5}")
    @CsvSource(delimiter = '|', value = {
            "DEBIT  | 0                    | EUR | x   | DE89370400440532013000 | ck_transactions_amount_positive",
            "DEBIT  | -1                   | EUR | x   | DE89370400440532013000 | ck_transactions_amount_positive",
            "DEBIT  | 1                    | eur | x   | DE89370400440532013000 | ck_transactions_currency_format",
            "DEBIT  | 1                    | EUR | '  '| DE89370400440532013000 | ck_transactions_description_not_blank",
            "DEBIT  | 1                    | EUR | x   | de89370400440532013000 | ck_transactions_iban_format",
            "DEBIT  | 1                    | EUR | x   | DE89                   | ck_transactions_iban_format",
            "REFUND | 1                    | EUR | x   | DE89370400440532013000 | ck_transactions_direction"})
    void checkConstraintsRejectInvalidRows(String direction, String amount, String currency, String description,
                                           String iban, String constraint) {
        UUID userId = insertUser("checks@example.com");
        assertThatThrownBy(() -> insertRaw(userId, direction, amount, currency, description, iban))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    @Test
    void amountBeyondPrecisionIsRejectedNotTruncated() {
        UUID userId = insertUser("precision@example.com");
        assertThatThrownBy(() -> insertRaw(userId, "DEBIT", "10000000000000000", "EUR", "x", VALID_IBAN))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void idempotencyKeyIsUniquePerUserOnly() {
        UUID alice = insertUser("alice@example.com");
        UUID bob = insertUser("bob@example.com");
        String sql = """
                INSERT INTO transactions (id, user_id, direction, amount, currency, description, counterparty_iban,
                                          idempotency_key, request_hash, created_at)
                VALUES (?, ?, 'DEBIT', 1, 'EUR', 'x', ?, 'same-key-123', ?, now())""";
        String hash = "a".repeat(64);
        jdbcTemplate.update(sql, UUID.randomUUID(), alice, VALID_IBAN, hash);
        jdbcTemplate.update(sql, UUID.randomUUID(), bob, VALID_IBAN, hash);
        assertThatThrownBy(() -> jdbcTemplate.update(sql, UUID.randomUUID(), alice, VALID_IBAN, hash))
                .isInstanceOf(DuplicateKeyException.class);
    }
}
