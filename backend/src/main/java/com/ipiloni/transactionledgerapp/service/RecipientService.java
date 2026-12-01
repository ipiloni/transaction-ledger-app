package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.dto.CreateRecipientRequest;
import com.ipiloni.transactionledgerapp.dto.RecipientResponse;
import com.ipiloni.transactionledgerapp.entity.Recipient;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.RecipientRepository;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Saved recipients (payees the user records transactions with often). Every operation is scoped by the
 * authenticated owner.
 */
@Slf4j
@Service
public class RecipientService {

    /** Keeps the unpaginated list small and bounds what one account can store. */
    static final int MAX_RECIPIENTS = 100;

    private final RecipientRepository recipientRepository;
    private final UserRepository userRepository;

    public RecipientService(RecipientRepository recipientRepository, UserRepository userRepository) {
        this.recipientRepository = recipientRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<RecipientResponse> list(UUID ownerId) {
        return recipientRepository.findByUserIdOrderByNameAscIdAsc(ownerId).stream()
                .map(RecipientResponse::from)
                .toList();
    }

    @Transactional
    public RecipientResponse create(UUID ownerId, CreateRecipientRequest request) {
        if (recipientRepository.findByUserIdAndIban(ownerId, request.iban()).isPresent()) {
            throw new ApiException(ErrorCode.RECIPIENT_ALREADY_SAVED);
        }
        // ponytail: count-then-insert lets simultaneous saves overshoot the cap by a few; it bounds storage,
        // not money. Lock the owner row first if it ever has to be exact.
        if (recipientRepository.countByUserId(ownerId) >= MAX_RECIPIENTS) {
            throw new ApiException(ErrorCode.RECIPIENT_LIMIT_REACHED);
        }
        try {
            Recipient saved = recipientRepository.saveAndFlush(
                    new Recipient(userRepository.getReferenceById(ownerId), request.name(), request.iban()));
            log.info("Recipient saved id={} owner={}", saved.getId(), ownerId);
            return RecipientResponse.from(saved);
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            // The same IBAN was saved by a parallel request between the check and the insert.
            throw new ApiException(ErrorCode.RECIPIENT_ALREADY_SAVED);
        }
    }

    /** Missing and foreign ids are indistinguishable (404), like transactions. */
    @Transactional
    public void delete(UUID ownerId, UUID recipientId) {
        if (recipientRepository.deleteByIdAndUserId(recipientId, ownerId) == 0) {
            throw new ApiException(ErrorCode.RECIPIENT_NOT_FOUND);
        }
    }
}
