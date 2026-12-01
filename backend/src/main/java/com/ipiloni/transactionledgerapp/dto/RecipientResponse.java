package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.entity.Recipient;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Saved payee")
public record RecipientResponse(
        @Schema(example = "5b0e7c2a-4d1f-4a8e-9f3c-1a2b3c4d5e6f") UUID id,
        @Schema(example = "Northside Lettings") String name,
        @Schema(example = "GB82WEST12345698765432") String iban,
        @Schema(example = "2026-12-01T09:00:00Z") Instant createdAt) {

    public static RecipientResponse from(Recipient recipient) {
        return new RecipientResponse(recipient.getId(), recipient.getName(), recipient.getIban(),
                recipient.getCreatedAt());
    }
}
