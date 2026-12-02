package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.PageResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.dto.TransactionSummaryResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionSummaryResponse.CurrencyTotals;
import com.ipiloni.transactionledgerapp.entity.Recipient;
import com.ipiloni.transactionledgerapp.entity.Transaction;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.entity.User;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.RecipientRepository;
import com.ipiloni.transactionledgerapp.repository.TransactionRepository;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final String IBAN = "DE89370400440532013000";

    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RecipientRepository recipientRepository;
    @Mock
    private PlatformTransactionManager transactionManager;

    private TransactionService service;
    private User owner;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new TransactionService(transactionRepository, userRepository, recipientRepository, transactionManager);
        owner = new User("owner@example.com", "hash", "Jane Doe");
    }

    private static CreateTransactionRequest request(String amount, String currency) {
        return new CreateTransactionRequest(TransactionDirection.DEBIT, new BigDecimal(amount), currency,
                "Rent", IBAN);
    }

    private void saveReturnsArgument() {
        when(userRepository.getReferenceById(OWNER)).thenReturn(owner);
        when(transactionRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createAssignsTheAuthenticatedOwnerAndNormalizesTheAmount() {
        saveReturnsArgument();

        TransactionService.CreationResult result = service.create(OWNER, null, request("10.5", "EUR"));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUser()).isSameAs(owner);
        assertThat(saved.getValue().getAmount()).isEqualTo(new BigDecimal("10.50"));
        assertThat(saved.getValue().getIdempotencyKey()).isNull();
        assertThat(saved.getValue().getRequestHash()).isNull();
        assertThat(result.replayed()).isFalse();
        assertThat(result.transaction().amount()).isEqualTo(new BigDecimal("10.50"));
        verify(transactionRepository, never()).findByUserIdAndIdempotencyKey(any(), any());
    }

    @Test
    void aSavedRecipientsNameIsKeptWithTheTransaction() {
        saveReturnsArgument();
        when(recipientRepository.findByUserIdAndIban(OWNER, IBAN))
                .thenReturn(Optional.of(new Recipient(owner, "Northside Lettings", IBAN)));

        service.create(OWNER, null, request("10", "EUR"));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCounterpartyName()).isEqualTo("Northside Lettings");
    }

    @Test
    void createRejectsMoreDecimalsThanTheCurrencyAllows() {
        assertThatThrownBy(() -> service.create(OWNER, null, request("1.5", "JPY")))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(ex.getClientMessage()).isEqualTo("amount: must have at most 0 decimal places for JPY");
                });
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    void normalizeAmountIgnoresTrailingZerosAndNeverRounds() {
        assertThat(TransactionService.normalizeAmount(new BigDecimal("10.5000"), "EUR")).isEqualTo("10.50");
        assertThat(TransactionService.normalizeAmount(new BigDecimal("1E+3"), "JPY")).isEqualTo("1000");
        assertThat(TransactionService.normalizeAmount(new BigDecimal("1.234"), "KWD")).isEqualTo("1.234");
        assertThatThrownBy(() -> TransactionService.normalizeAmount(new BigDecimal("1.2345"), "KWD"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void requestHashIsStableForEquivalentPayloadsAndDiffersOtherwise() {
        String a = TransactionService.requestHash(request("10", "EUR"), new BigDecimal("10.00"));
        String b = TransactionService.requestHash(request("10.00", "EUR"), new BigDecimal("10.00"));
        String c = TransactionService.requestHash(request("10", "EUR"), new BigDecimal("11.00"));
        assertThat(a).hasSize(64).isEqualTo(b).isNotEqualTo(c);
    }

    @Test
    void createWithANewIdempotencyKeyStoresKeyAndHash() {
        saveReturnsArgument();
        when(transactionRepository.findByUserIdAndIdempotencyKey(OWNER, "key-12345")).thenReturn(Optional.empty());

        service.create(OWNER, "key-12345", request("10", "EUR"));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getIdempotencyKey()).isEqualTo("key-12345");
        assertThat(saved.getValue().getRequestHash()).hasSize(64);
    }

    @Test
    void replayReturnsTheOriginalForTheSamePayload() {
        CreateTransactionRequest request = request("10", "EUR");
        Transaction original = new Transaction(owner, TransactionDirection.DEBIT, new BigDecimal("10.00"), "EUR",
                "Rent", IBAN, null, "key-12345", TransactionService.requestHash(request, new BigDecimal("10.00")));
        when(transactionRepository.findByUserIdAndIdempotencyKey(OWNER, "key-12345")).thenReturn(Optional.of(original));

        TransactionService.CreationResult result = service.create(OWNER, "key-12345", request);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transaction().id()).isEqualTo(original.getId());
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    @Test
    void replayWithADifferentPayloadIsRejected() {
        Transaction original = new Transaction(owner, TransactionDirection.DEBIT, new BigDecimal("10.00"), "EUR",
                "Rent", IBAN, null, "key-12345", "0".repeat(64));
        when(transactionRepository.findByUserIdAndIdempotencyKey(OWNER, "key-12345")).thenReturn(Optional.of(original));

        assertThatThrownBy(() -> service.create(OWNER, "key-12345", request("10", "EUR")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
    }

    @Test
    void concurrentDuplicateKeyReplaysTheWinner() {
        CreateTransactionRequest request = request("10", "EUR");
        Transaction winner = new Transaction(owner, TransactionDirection.DEBIT, new BigDecimal("10.00"), "EUR",
                "Rent", IBAN, null, "key-12345", TransactionService.requestHash(request, new BigDecimal("10.00")));
        when(userRepository.getReferenceById(OWNER)).thenReturn(owner);
        when(transactionRepository.findByUserIdAndIdempotencyKey(OWNER, "key-12345"))
                .thenReturn(Optional.empty()).thenReturn(Optional.of(winner));
        when(transactionRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        TransactionService.CreationResult result = service.create(OWNER, "key-12345", request);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transaction().id()).isEqualTo(winner.getId());
    }

    @Test
    void integrityViolationThatIsNotAnIdempotencyRaceIsPropagated() {
        when(userRepository.getReferenceById(OWNER)).thenReturn(owner);
        when(transactionRepository.findByUserIdAndIdempotencyKey(OWNER, "key-12345")).thenReturn(Optional.empty());
        DataIntegrityViolationException violation = new DataIntegrityViolationException("fk");
        when(transactionRepository.saveAndFlush(any())).thenThrow(violation);

        assertThatThrownBy(() -> service.create(OWNER, "key-12345", request("10", "EUR"))).isSameAs(violation);
    }

    @Test
    void getReturnsOnlyTheOwnersTransaction() {
        Transaction transaction = new Transaction(owner, TransactionDirection.CREDIT, new BigDecimal("5.00"), "EUR",
                "x", IBAN, null, null, null);
        when(transactionRepository.findByIdAndUserId(transaction.getId(), OWNER)).thenReturn(Optional.of(transaction));

        TransactionResponse response = service.get(OWNER, transaction.getId());

        assertThat(response.id()).isEqualTo(transaction.getId());
        assertThat(response.direction()).isEqualTo(TransactionDirection.CREDIT);
    }

    @Test
    void getOfAMissingOrForeignTransactionIsNotFound() {
        UUID id = UUID.randomUUID();
        when(transactionRepository.findByIdAndUserId(id, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(OWNER, id))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TRANSACTION_NOT_FOUND));
    }

    @Test
    void listSubstitutesOpenBoundsAndAlwaysAddsTheIdTiebreaker() {
        when(transactionRepository.findByUserIdAndCreatedAtBetween(eq(OWNER), any(), any(), any()))
                .thenReturn(Page.empty());

        service.list(OWNER, null, null, null, 2, 30, TransactionSort.AMOUNT_ASC);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(transactionRepository).findByUserIdAndCreatedAtBetween(eq(OWNER),
                eq(TransactionService.MIN_CREATED_AT), eq(TransactionService.MAX_CREATED_AT), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(30);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Order.asc("currency"),
                Sort.Order.asc("signedAmount"), Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Test
    void listPassesExplicitBoundsAndMapsThePage() {
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-01-31T00:00:00Z");
        Transaction transaction = new Transaction(owner, TransactionDirection.DEBIT, new BigDecimal("1.00"), "EUR",
                "x", IBAN, null, null, null);
        when(transactionRepository.findByUserIdAndCreatedAtBetween(eq(OWNER), eq(from), eq(to), any()))
                .thenReturn(new PageImpl<>(List.of(transaction), PageRequest.of(0, 20), 1));

        PageResponse<TransactionResponse> page = service.list(OWNER, from, to, null, 0, 20, TransactionSort.CREATED_AT_DESC);

        assertThat(page.content()).extracting(TransactionResponse::id).containsExactly(transaction.getId());
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.first()).isTrue();
        assertThat(page.last()).isTrue();
    }

    @Test
    void listAcceptsEqualBoundsAndRejectsInvertedOnes() {
        Instant instant = Instant.parse("2026-01-01T00:00:00Z");
        when(transactionRepository.findByUserIdAndCreatedAtBetween(any(), any(), any(), any())).thenReturn(Page.empty());
        service.list(OWNER, instant, instant, null, 0, 20, TransactionSort.CREATED_AT_DESC);

        assertThatThrownBy(() -> service.list(OWNER, instant.plusSeconds(1), instant, null, 0, 20,
                TransactionSort.CREATED_AT_DESC))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_DATE_RANGE));
    }

    @Test
    void listFiltersByDirectionWhenAsked() {
        when(transactionRepository.findByUserIdAndDirectionAndCreatedAtBetween(any(), any(), any(), any(), any()))
                .thenReturn(Page.empty());

        service.list(OWNER, null, null, TransactionDirection.CREDIT, 0, 20, TransactionSort.CREATED_AT_DESC);

        verify(transactionRepository).findByUserIdAndDirectionAndCreatedAtBetween(eq(OWNER),
                eq(TransactionDirection.CREDIT), eq(TransactionService.MIN_CREATED_AT),
                eq(TransactionService.MAX_CREATED_AT), any());
    }

    @Test
    void summaryMergesDirectionsPerCurrencyAtTheCurrencysScaleLargestFirst() {
        when(transactionRepository.sumByCurrencyAndDirection(eq(OWNER), any(), any())).thenReturn(List.of(
                totals("USD", TransactionDirection.DEBIT, "120.0000", 1),
                totals("EUR", TransactionDirection.CREDIT, "2850.0000", 1),
                totals("EUR", TransactionDirection.DEBIT, "542.2500", 3),
                totals("JPY", TransactionDirection.CREDIT, "9800.0000", 2)));

        TransactionSummaryResponse summary = service.summary(OWNER, null, null);

        assertThat(summary.currencies()).extracting(CurrencyTotals::currency).containsExactly("JPY", "EUR", "USD");
        CurrencyTotals eur = summary.currencies().get(1);
        assertThat(eur.received()).isEqualByComparingTo("2850").hasToString("2850.00");
        assertThat(eur.sent()).hasToString("542.25");
        assertThat(eur.receivedCount()).isEqualTo(1);
        assertThat(eur.sentCount()).isEqualTo(3);
        CurrencyTotals usd = summary.currencies().get(2);
        assertThat(usd.received()).hasToString("0.00");
        assertThat(usd.receivedCount()).isZero();
        assertThat(summary.currencies().get(0).sent()).hasToString("0");
    }

    @Test
    void summaryRejectsAnInvertedRange() {
        Instant instant = Instant.parse("2026-01-01T00:00:00Z");
        assertThatThrownBy(() -> service.summary(OWNER, instant.plusSeconds(1), instant))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_DATE_RANGE));
    }

    private static TransactionRepository.Totals totals(String currency, TransactionDirection direction, String total,
                                                       long count) {
        return new TransactionRepository.Totals() {
            @Override
            public String getCurrency() {
                return currency;
            }

            @Override
            public TransactionDirection getDirection() {
                return direction;
            }

            @Override
            public BigDecimal getTotal() {
                return new BigDecimal(total);
            }

            @Override
            public long getCount() {
                return count;
            }
        };
    }
}
