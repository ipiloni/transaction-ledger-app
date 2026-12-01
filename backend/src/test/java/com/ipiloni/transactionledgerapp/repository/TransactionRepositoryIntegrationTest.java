package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.entity.Transaction;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.entity.User;
import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final Instant MIN = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant MAX = Instant.parse("9999-12-31T23:59:59.999999Z");

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private User saveUser(String email) {
        return userRepository.saveAndFlush(new User(email, "hash", "Jane Doe"));
    }

    @Test
    void persistsAndReadsBackExactValues() {
        User user = saveUser("exact@example.com");
        Transaction saved = transactionRepository.saveAndFlush(new Transaction(user, TransactionDirection.CREDIT,
                new BigDecimal("999999999999999.9999"), "EUR", "Café ☕ – 東京", VALID_IBAN, null, null, null));

        Transaction loaded = transactionRepository.findByIdAndUserId(saved.getId(), user.getId()).orElseThrow();

        assertThat(loaded.getAmount()).isEqualByComparingTo("999999999999999.9999");
        assertThat(loaded.getDescription()).isEqualTo("Café ☕ – 東京");
        assertThat(loaded.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(loaded.getDirection()).isEqualTo(TransactionDirection.CREDIT);
    }

    @Test
    void smallestPositiveAmountIsStored() {
        User user = saveUser("tiny@example.com");
        Transaction saved = transactionRepository.saveAndFlush(new Transaction(user, TransactionDirection.DEBIT,
                new BigDecimal("0.0001"), "CLF", "x", VALID_IBAN, null, null, null));
        assertThat(transactionRepository.findByIdAndUserId(saved.getId(), user.getId()).orElseThrow().getAmount())
                .isEqualByComparingTo("0.0001");
    }

    @Test
    void readsAreScopedToTheOwner() {
        User alice = saveUser("alice@example.com");
        User bob = saveUser("bob@example.com");
        UUID aliceTx = insertTransaction(alice.getId(), "10", Instant.parse("2026-01-01T00:00:00Z"));
        insertTransaction(bob.getId(), "20", Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(transactionRepository.findByIdAndUserId(aliceTx, bob.getId())).isEmpty();
        Page<Transaction> bobsPage = transactionRepository.findByUserIdAndCreatedAtBetween(
                bob.getId(), MIN, MAX, PageRequest.of(0, 10));
        assertThat(bobsPage.getContent()).extracting(Transaction::getId).doesNotContain(aliceTx);
        assertThat(bobsPage.getTotalElements()).isEqualTo(1);
    }

    @Test
    void dateRangeIsInclusiveOnBothEnds() {
        User user = saveUser("range@example.com");
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-01-31T23:59:59Z");
        insertTransaction(user.getId(), "1", from.minusNanos(1_000));
        UUID atStart = insertTransaction(user.getId(), "2", from);
        UUID atEnd = insertTransaction(user.getId(), "3", to);
        insertTransaction(user.getId(), "4", to.plusNanos(1_000));

        Page<Transaction> page = transactionRepository.findByUserIdAndCreatedAtBetween(
                user.getId(), from, to, PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Transaction::getId).containsExactlyInAnyOrder(atStart, atEnd);
    }

    @Test
    void equalTimestampsAreOrderedDeterministicallyById() {
        User user = saveUser("ties@example.com");
        Instant sameInstant = Instant.parse("2026-03-01T12:00:00Z");
        List<UUID> ids = IntStream.range(0, 7).mapToObj(i -> insertTransaction(user.getId(), "1", sameInstant)).toList();

        List<UUID> pagedIds = IntStream.range(0, 4)
                .mapToObj(page -> transactionRepository.findByUserIdAndCreatedAtBetween(user.getId(), MIN, MAX,
                        PageRequest.of(page, 2, TransactionSort.CREATED_AT_DESC.toSort())))
                .flatMap(page -> page.getContent().stream())
                .map(Transaction::getId)
                .toList();

        assertThat(pagedIds).hasSize(7).doesNotHaveDuplicates()
                // PostgreSQL orders uuids as unsigned bytes, i.e. like their hex strings
                // (java.util.UUID.compareTo uses signed longs and would disagree).
                .isEqualTo(ids.stream().sorted(Comparator.comparing(UUID::toString).reversed()).toList());
    }

    @Test
    void paginationMetadataIsComputedByTheDatabase() {
        User user = saveUser("pages@example.com");
        IntStream.range(0, 5).forEach(i -> insertTransaction(user.getId(), "1", Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i)));

        Page<Transaction> last = transactionRepository.findByUserIdAndCreatedAtBetween(
                user.getId(), MIN, MAX, PageRequest.of(2, 2));
        Page<Transaction> beyond = transactionRepository.findByUserIdAndCreatedAtBetween(
                user.getId(), MIN, MAX, PageRequest.of(9, 2));

        assertThat(last.getContent()).hasSize(1);
        assertThat(last.getTotalElements()).isEqualTo(5);
        assertThat(last.getTotalPages()).isEqualTo(3);
        assertThat(last.isLast()).isTrue();
        assertThat(beyond.getContent()).isEmpty();
        assertThat(beyond.getTotalElements()).isEqualTo(5);
    }

    @Test
    void failedWriteRollsBackTheWholeTransaction() {
        User user = saveUser("rollback@example.com");
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            transactionRepository.saveAndFlush(new Transaction(user, TransactionDirection.DEBIT, BigDecimal.ONE,
                    "EUR", "first", VALID_IBAN, null, null, null));
            // Violates ck_transactions_amount_positive: the first insert must be rolled back too.
            transactionRepository.saveAndFlush(new Transaction(user, TransactionDirection.DEBIT,
                    new BigDecimal("-1"), "EUR", "second", VALID_IBAN, null, null, null));
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isZero();
    }
}
