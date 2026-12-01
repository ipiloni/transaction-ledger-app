package com.ipiloni.transactionledgerapp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** A counterparty saved by a user to record transactions faster. Immutable: renaming means deleting and saving again. */
@Entity
@Table(name = "recipients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recipient implements Persistable<UUID> {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, updatable = false, length = 100)
    private String name;

    @Column(nullable = false, updatable = false, length = 34)
    private String iban;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Recipient(User user, String name, String iban) {
        this.id = UUID.randomUUID();
        this.user = user;
        this.name = name;
        this.iban = iban;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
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
