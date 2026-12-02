package com.ipiloni.transactionledgerapp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Immutable ledger entry. There are no setters: a recorded transaction is never modified.
 */
@Entity
@Table(name = "transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transaction implements Persistable<UUID> {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 6)
    private TransactionDirection direction;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(nullable = false, updatable = false, length = 255)
    private String description;

    @Column(name = "counterparty_iban", nullable = false, updatable = false, length = 34)
    private String counterpartyIban;

    /** The saved recipient's name when the IBAN is one of the owner's recipients; null otherwise. */
    @Column(name = "counterparty_name", updatable = false, length = 100)
    private String counterpartyName;

    @Column(name = "idempotency_key", updatable = false, length = 64)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_hash", updatable = false, length = 64)
    private String requestHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Computed by the database (+amount received, -amount sent); mapped only so queries can sort on it. */
    @Getter(AccessLevel.NONE)
    @Column(name = "signed_amount", insertable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal signedAmount;

    public Transaction(User user, TransactionDirection direction, BigDecimal amount, String currency,
                       String description, String counterpartyIban, String counterpartyName,
                       String idempotencyKey, String requestHash) {
        this(user, direction, amount, currency, description, counterpartyIban, counterpartyName, idempotencyKey,
                requestHash, Instant.now());
    }

    /** Allows an explicit creation time (used by tests to build deterministic histories). */
    Transaction(User user, TransactionDirection direction, BigDecimal amount, String currency,
                String description, String counterpartyIban, String counterpartyName, String idempotencyKey,
                String requestHash, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.user = user;
        this.direction = direction;
        this.amount = amount;
        this.currency = currency;
        this.description = description;
        this.counterpartyIban = counterpartyIban;
        this.counterpartyName = counterpartyName;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        // PostgreSQL stores microseconds; truncating keeps the in-memory value equal to the stored one.
        this.createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
    }

    /** Ids are assigned in Java, so Spring Data needs this flag to INSERT directly instead of merging. */
    @Transient
    @Getter(AccessLevel.NONE)
    private boolean isNew = true;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }
}
