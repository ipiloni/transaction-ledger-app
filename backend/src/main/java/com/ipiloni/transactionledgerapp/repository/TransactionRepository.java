package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.entity.Transaction;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every read is scoped by the owner's id at database level (BOLA prevention).
 * This extends the bare {@link Repository} on purpose: inheriting JpaRepository would expose
 * owner-agnostic methods such as findAll() and findById() that could leak other users' data.
 */
public interface TransactionRepository extends Repository<Transaction, UUID> {

    Transaction saveAndFlush(Transaction transaction);

    /** Both bounds are inclusive (SQL BETWEEN). Served by ix_transactions_user_created. */
    Page<Transaction> findByUserIdAndCreatedAtBetween(UUID userId, Instant from, Instant to, Pageable pageable);

    /** The same range scan, keeping only one direction (received or sent). */
    Page<Transaction> findByUserIdAndDirectionAndCreatedAtBetween(UUID userId, TransactionDirection direction,
                                                                  Instant from, Instant to, Pageable pageable);

    /** The export: the same range scan, the first {@code limit} rows in one query (no count, no pages). */
    List<Transaction> findByUserIdAndCreatedAtBetween(UUID userId, Instant from, Instant to, Sort sort, Limit limit);

    List<Transaction> findByUserIdAndDirectionAndCreatedAtBetween(UUID userId, TransactionDirection direction,
                                                                  Instant from, Instant to, Sort sort, Limit limit);

    /**
     * Totals per currency and direction in a range: one GROUP BY over the same index range scan, so
     * the database adds the amounts and only a handful of rows come back.
     */
    @Query("""
            select t.currency as currency, t.direction as direction, sum(t.amount) as total, count(t) as count
            from Transaction t
            where t.user.id = :userId and t.createdAt between :from and :to
            group by t.currency, t.direction""")
    List<Totals> sumByCurrencyAndDirection(@Param("userId") UUID userId, @Param("from") Instant from,
                                           @Param("to") Instant to);

    /** One row of {@link #sumByCurrencyAndDirection}. */
    interface Totals {
        String getCurrency();

        TransactionDirection getDirection();

        BigDecimal getTotal();

        long getCount();
    }

    Optional<Transaction> findByIdAndUserId(UUID id, UUID userId);

    Optional<Transaction> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
