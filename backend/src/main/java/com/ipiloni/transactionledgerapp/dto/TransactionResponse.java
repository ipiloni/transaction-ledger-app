package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.entity.Transaction;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/** Transaction as exposed by the API. Contains no information about the owner. */
@Schema(description = "Recorded transaction")
public record TransactionResponse(
        @Schema(example = "3f1c2b0e-8a4d-4c1e-9b7a-2d5e6f708192") UUID id,
        @Schema(example = "DEBIT") TransactionDirection direction,
        @Schema(example = "1250.50", types = {"number"}, format = "decimal") BigDecimal amount,
        @Schema(example = "EUR") String currency,
        @Schema(example = "Monthly rent payment") String description,
        @Schema(example = "DE89370400440532013000") String counterpartyIban,
        @Schema(description = "The saved recipient's name when the counterparty IBAN is one of the user's "
                + "recipients", example = "Northside Lettings", types = {"string", "null"}) String counterpartyName,
        @Schema(example = "2026-12-01T09:00:00Z") Instant createdAt) {

    /**
     * Amounts are exposed with exactly the currency's minor units (1250.50 EUR, 1000 JPY) regardless of
     * the NUMERIC(19,4) storage scale. Stored amounts never exceed those units, so this never rounds.
     */
    public static TransactionResponse from(Transaction transaction) {
        int minorUnits = Currency.getInstance(transaction.getCurrency()).getDefaultFractionDigits();
        return new TransactionResponse(
                transaction.getId(),
                transaction.getDirection(),
                transaction.getAmount().setScale(minorUnits, RoundingMode.UNNECESSARY),
                transaction.getCurrency(),
                transaction.getDescription(),
                transaction.getCounterpartyIban(),
                transaction.getCounterpartyName(),
                transaction.getCreatedAt());
    }
}
