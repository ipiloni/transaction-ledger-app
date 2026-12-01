package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.entity.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.time.Instant;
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

    Optional<Transaction> findByIdAndUserId(UUID id, UUID userId);

    Optional<Transaction> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
