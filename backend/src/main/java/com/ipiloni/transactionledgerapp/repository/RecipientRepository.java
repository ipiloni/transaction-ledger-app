package com.ipiloni.transactionledgerapp.repository;

import com.ipiloni.transactionledgerapp.entity.Recipient;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Owner-scoped like {@link TransactionRepository}: it extends the bare {@link Repository} so there is
 * no findAll() or findById() that could read another user's recipients.
 */
public interface RecipientRepository extends Repository<Recipient, UUID> {

    Recipient saveAndFlush(Recipient recipient);

    /** Served by ix_recipients_user_name. A user holds at most a few dozen, so no pagination. */
    List<Recipient> findByUserIdOrderByNameAscIdAsc(UUID userId);

    Optional<Recipient> findByIdAndUserId(UUID id, UUID userId);

    Optional<Recipient> findByUserIdAndIban(UUID userId, String iban);

    long countByUserId(UUID userId);

    long deleteByIdAndUserId(UUID id, UUID userId);
}
