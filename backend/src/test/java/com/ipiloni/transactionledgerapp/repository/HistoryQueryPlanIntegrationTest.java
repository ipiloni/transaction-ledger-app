package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import com.ipiloni.transactionledgerapp.support.SqlCapture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Query plans of the SQL Hibernate really generates for the history (the page and its count), captured
 * with {@link SqlCapture} and explained as PostgreSQL generic plans, so a change in the repository
 * methods, the sort options or the indexes cannot silently turn a page into a table scan.
 */
class HistoryQueryPlanIntegrationTest extends AbstractIntegrationTest {

    private static final Instant FROM = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-31T23:59:59Z");
    private static final Pattern PARAMETER = Pattern.compile("\\?");

    @Autowired
    private TransactionRepository transactionRepository;

    private UUID owner;

    @BeforeEach
    void seed() {
        owner = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO users (id, email, password_hash, full_name, created_at) "
                + "VALUES (?, 'plan@example.com', 'x', 'Jane Doe', now())", owner);
        for (int i = 0; i < 50; i++) {
            insertTransaction(owner, "1.00", FROM.plusSeconds(i));
        }
        // Outside a transaction: VACUUM fills the visibility map that index-only scans rely on.
        jdbcTemplate.execute("VACUUM ANALYZE transactions");
    }

    @ParameterizedTest
    @EnumSource(TransactionSort.class)
    void everyPageAndItsCountStayInsideTheOwnersIndexRange(TransactionSort sort) throws Exception {
        PageRequest secondPage = PageRequest.of(1, 20, sort.toSort()); // a full page, so the count runs too
        List<String> all = SqlCapture.during(() ->
                transactionRepository.findByUserIdAndCreatedAtBetween(owner, FROM, TO, secondPage));
        List<String> received = SqlCapture.during(() -> transactionRepository
                .findByUserIdAndDirectionAndCreatedAtBetween(owner, TransactionDirection.CREDIT, FROM, TO, secondPage));

        for (List<String> statements : List.of(all, received)) {
            assertThat(statements).hasSize(2);
            String page = plan(statements.stream().filter(sql -> !isCount(sql)).findFirst().orElseThrow());
            String count = plan(statements.stream().filter(HistoryQueryPlanIntegrationTest::isCount).findFirst()
                    .orElseThrow());

            assertThat(page).contains("ix_transactions_user_created").doesNotContain("Seq Scan");
            if (sort == TransactionSort.CREATED_AT_DESC || sort == TransactionSort.CREATED_AT_ASC) {
                assertThat(page).as("the index already returns rows in date order").doesNotContain("Sort");
            }
            // With direction in INCLUDE, even the received/sent count never reads the table.
            assertThat(count).contains("Index Only Scan using ix_transactions_user_created");
        }
    }

    private static boolean isCount(String sql) {
        return sql.startsWith("select count(");
    }

    /**
     * EXPLAIN (GENERIC_PLAN) accepts $1, $2... placeholders, so the statement is explained exactly as sent.
     * It needs the simple query protocol: the driver's default would try to bind values for them.
     */
    private String plan(String sql) throws SQLException {
        AtomicInteger position = new AtomicInteger();
        String numbered = PARAMETER.matcher(sql)
                .replaceAll(match -> Matcher.quoteReplacement("$" + position.incrementAndGet()));
        HikariDataSource pool = (HikariDataSource) jdbcTemplate.getDataSource();
        Properties settings = new Properties();
        settings.setProperty("user", pool.getUsername());
        settings.setProperty("password", pool.getPassword());
        settings.setProperty("preferQueryMode", "simple");
        try (Connection connection = DriverManager.getConnection(pool.getJdbcUrl(), settings);
             Statement statement = connection.createStatement()) {
            // A 50-row table would otherwise be read sequentially whatever the indexes.
            statement.execute("SET enable_seqscan = off");
            StringBuilder plan = new StringBuilder();
            try (ResultSet rows = statement.executeQuery("EXPLAIN (GENERIC_PLAN) " + numbered)) {
                while (rows.next()) {
                    plan.append(rows.getString(1)).append('\n');
                }
            }
            return plan.toString();
        }
    }
}
