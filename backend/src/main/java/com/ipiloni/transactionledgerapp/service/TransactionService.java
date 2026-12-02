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
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.RecipientRepository;
import com.ipiloni.transactionledgerapp.repository.TransactionRepository;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Transaction use cases. The owner id always comes from the authenticated principal (never from
 * the request) and every repository call is scoped by it.
 */
@Slf4j
@Service
public class TransactionService {

    /** Substitutes for an open-ended date range; both lie inside PostgreSQL's timestamptz range. */
    static final Instant MIN_CREATED_AT = Instant.parse("0001-01-01T00:00:00Z");
    static final Instant MAX_CREATED_AT = Instant.parse("9999-12-31T23:59:59.999999Z");

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final RecipientRepository recipientRepository;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readOnlyTemplate;

    public TransactionService(TransactionRepository transactionRepository, UserRepository userRepository,
                              RecipientRepository recipientRepository, PlatformTransactionManager transactionManager) {
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.recipientRepository = recipientRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTemplate.setReadOnly(true);
    }

    /** Result of a create call; {@code replayed} is true when an idempotent retry returned the original. */
    public record CreationResult(TransactionResponse transaction, boolean replayed) {
    }

    /**
     * Records a transaction for {@code ownerId}. With an idempotency key, a retry carrying the same
     * payload returns the original transaction instead of creating a duplicate, and the same key
     * with a different payload is rejected.
     *
     * <p>Not annotated with @Transactional on purpose: the insert and the conflict recovery must run
     * in separate transactions, because PostgreSQL aborts a transaction after a constraint violation.
     */
    public CreationResult create(UUID ownerId, String idempotencyKey, CreateTransactionRequest request) {
        BigDecimal amount = normalizeAmount(request.amount(), request.currency());
        if (idempotencyKey == null) {
            return new CreationResult(insert(ownerId, request, amount, null, null), false);
        }
        String requestHash = requestHash(request, amount);
        Optional<Transaction> previous = findByIdempotencyKey(ownerId, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), requestHash);
        }
        try {
            return new CreationResult(insert(ownerId, request, amount, idempotencyKey, requestHash), false);
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            // A concurrent request with the same key won the race on ux_transactions_user_idempotency_key.
            Transaction winner = findByIdempotencyKey(ownerId, idempotencyKey)
                    .orElseThrow(() -> concurrentDuplicate);
            return replay(winner, requestHash);
        }
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(UUID ownerId, UUID transactionId) {
        // Missing and foreign ids are indistinguishable (404) so ids cannot be probed.
        return transactionRepository.findByIdAndUserId(transactionId, ownerId)
                .map(TransactionResponse::from)
                .orElseThrow(() -> new ApiException(ErrorCode.TRANSACTION_NOT_FOUND));
    }

    /**
     * Both bounds are inclusive; a missing bound means "unbounded" on that side. A null direction
     * lists both received and sent transactions.
     */
    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> list(UUID ownerId, Instant from, Instant to, TransactionDirection direction,
                                                  int page, int size, TransactionSort sort) {
        requireValidRange(from, to);
        PageRequest pageRequest = PageRequest.of(page, size, sort.toSort());
        Instant lower = from == null ? MIN_CREATED_AT : from;
        Instant upper = to == null ? MAX_CREATED_AT : to;
        Page<Transaction> found = direction == null
                ? transactionRepository.findByUserIdAndCreatedAtBetween(ownerId, lower, upper, pageRequest)
                : transactionRepository.findByUserIdAndDirectionAndCreatedAtBetween(ownerId, direction, lower, upper,
                        pageRequest);
        return PageResponse.from(found.map(TransactionResponse::from));
    }

    /** The most rows one export may hold; beyond it the request is refused, never cut short. */
    public static final int MAX_EXPORT_ROWS = 10_000;
    private static final int EXPORT_BATCH = 1_000;

    /**
     * Every transaction matching the history filters, in the requested order, for a file export.
     *
     * <p>One REPEATABLE READ transaction reads all the batches from the same snapshot, so a transaction
     * recorded while the export runs can neither appear twice nor push another row out of a page. The
     * size is checked on the first batch, before anything is returned: an export is either complete or
     * refused ({@code EXPORT_TOO_LARGE}), never silently truncated.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<TransactionResponse> export(UUID ownerId, Instant from, Instant to, TransactionDirection direction,
                                            TransactionSort sort) {
        requireValidRange(from, to);
        Instant lower = from == null ? MIN_CREATED_AT : from;
        Instant upper = to == null ? MAX_CREATED_AT : to;
        List<TransactionResponse> rows = new ArrayList<>();
        Page<Transaction> batch;
        int page = 0;
        do {
            PageRequest pageRequest = PageRequest.of(page++, EXPORT_BATCH, sort.toSort());
            batch = direction == null
                    ? transactionRepository.findByUserIdAndCreatedAtBetween(ownerId, lower, upper, pageRequest)
                    : transactionRepository.findByUserIdAndDirectionAndCreatedAtBetween(ownerId, direction, lower,
                            upper, pageRequest);
            if (batch.getTotalElements() > MAX_EXPORT_ROWS) {
                throw new ApiException(ErrorCode.EXPORT_TOO_LARGE, "Too many transactions to export at once (at most "
                        + String.format(Locale.ROOT, "%,d", MAX_EXPORT_ROWS) + "); narrow the dates or the direction");
            }
            batch.forEach(transaction -> rows.add(TransactionResponse.from(transaction)));
        } while (batch.hasNext());
        return rows;
    }

    /** Money received and sent per currency in the range (bounds inclusive and optional, as in {@link #list}). */
    @Transactional(readOnly = true)
    public TransactionSummaryResponse summary(UUID ownerId, Instant from, Instant to) {
        requireValidRange(from, to);
        Map<String, CurrencyTotals> byCurrency = new HashMap<>();
        for (TransactionRepository.Totals row : transactionRepository.sumByCurrencyAndDirection(
                ownerId, from == null ? MIN_CREATED_AT : from, to == null ? MAX_CREATED_AT : to)) {
            int minorUnits = Currency.getInstance(row.getCurrency()).getDefaultFractionDigits();
            BigDecimal total = row.getTotal().setScale(minorUnits, RoundingMode.UNNECESSARY);
            CurrencyTotals current = byCurrency.getOrDefault(row.getCurrency(), new CurrencyTotals(row.getCurrency(),
                    BigDecimal.ZERO.setScale(minorUnits), BigDecimal.ZERO.setScale(minorUnits), 0, 0));
            byCurrency.put(row.getCurrency(), row.getDirection() == TransactionDirection.CREDIT
                    ? new CurrencyTotals(current.currency(), total, current.sent(), row.getCount(), current.sentCount())
                    : new CurrencyTotals(current.currency(), current.received(), total, current.receivedCount(),
                    row.getCount()));
        }
        List<CurrencyTotals> currencies = byCurrency.values().stream()
                .sorted(Comparator.comparing((CurrencyTotals totals) -> totals.received().add(totals.sent())).reversed()
                        .thenComparing(CurrencyTotals::currency))
                .toList();
        return new TransactionSummaryResponse(from, to, currencies);
    }

    private static void requireValidRange(Instant from, Instant to) {
        requireStorableInstant("from", from);
        requireStorableInstant("to", to);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
    }

    /** Instants outside this window cannot be compared with timestamptz (PostgreSQL would fail). */
    private static void requireStorableInstant(String name, Instant value) {
        if (value != null && (value.isBefore(MIN_CREATED_AT) || value.isAfter(MAX_CREATED_AT))) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    name + ": must be between " + MIN_CREATED_AT + " and " + MAX_CREATED_AT);
        }
    }

    private TransactionResponse insert(UUID ownerId, CreateTransactionRequest request, BigDecimal amount,
                                       String idempotencyKey, String requestHash) {
        // TransactionTemplate.execute is @Nullable by contract; saveAndFlush never returns null.
        Transaction saved = Objects.requireNonNull(transactionTemplate.execute(status -> transactionRepository.saveAndFlush(
                new Transaction(userRepository.getReferenceById(ownerId), request.direction(), amount,
                        request.currency(), request.description(), request.counterpartyIban(),
                        savedRecipientName(ownerId, request.counterpartyIban()), idempotencyKey, requestHash))),
                "saved transaction");
        log.info("Transaction recorded id={} owner={}", saved.getId(), ownerId);
        return TransactionResponse.from(saved);
    }

    /** When the IBAN is one of the owner's saved recipients, the entry keeps that name for the history. */
    private String savedRecipientName(UUID ownerId, String iban) {
        return recipientRepository.findByUserIdAndIban(ownerId, iban).map(Recipient::getName).orElse(null);
    }

    private Optional<Transaction> findByIdempotencyKey(UUID ownerId, String idempotencyKey) {
        Optional<Transaction> found = readOnlyTemplate.execute(
                status -> transactionRepository.findByUserIdAndIdempotencyKey(ownerId, idempotencyKey));
        return found == null ? Optional.empty() : found;
    }

    private static CreationResult replay(Transaction original, String requestHash) {
        if (!original.getRequestHash().equals(requestHash)) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        log.debug("Idempotent replay id={}", original.getId());
        return new CreationResult(TransactionResponse.from(original), true);
    }

    /**
     * Precision policy: the amount may not carry more decimals than the currency's minor units
     * (EUR 2, JPY 0, KWD 3). Trailing zeros are ignored ("10.500" EUR is fine) and the value is
     * rescaled to the currency's minor units, which never rounds because of the check above.
     */
    static BigDecimal normalizeAmount(BigDecimal amount, String currencyCode) {
        int minorUnits = Currency.getInstance(currencyCode).getDefaultFractionDigits();
        if (amount.stripTrailingZeros().scale() > minorUnits) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "amount: must have at most " + minorUnits + " decimal places for " + currencyCode);
        }
        return amount.setScale(minorUnits, RoundingMode.UNNECESSARY);
    }

    /** Fingerprint of the normalized payload, used to detect idempotency-key reuse. */
    static String requestHash(CreateTransactionRequest request, BigDecimal normalizedAmount) {
        String canonical = String.join("\u001F",
                request.direction().name(), normalizedAmount.toPlainString(), request.currency(),
                request.description(), request.counterpartyIban());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", impossible);
        }
    }
}
