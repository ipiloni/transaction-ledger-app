package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.validation.Iban;
import com.ipiloni.transactionledgerapp.validation.IsoCurrency;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Payload to record a transaction. There is deliberately no owner field: the owner is always the
 * authenticated user, and unknown JSON properties (e.g. "userId") are rejected.
 */
@Schema(description = "Transaction to record for the authenticated user")
public record CreateTransactionRequest(
        @Schema(description = "DEBIT for outgoing money, CREDIT for incoming money", example = "DEBIT")
        @NotNull
        TransactionDirection direction,

        @Schema(description = "Strictly positive amount. Up to 15 integer digits; decimals may not exceed "
                + "the currency's minor units (EUR 2, JPY 0, KWD 3). Never rounded.",
                example = "1250.50", types = {"number"}, format = "decimal")
        @NotNull @Positive @Digits(integer = 15, fraction = 4)
        BigDecimal amount,

        @Schema(description = "ISO 4217 code; trimmed and upper-cased", example = "EUR",
                minLength = 3, maxLength = 3)
        @NotBlank @IsoCurrency
        String currency,

        @Schema(description = "Free text; Unicode NFC-normalized and trimmed. Letters, digits, punctuation, "
                + "symbols and spaces only",
                example = "Monthly rent payment", maxLength = 255)
        @NotBlank @Size(max = 255)
        @Pattern(regexp = ValidationPatterns.FREE_TEXT, message = "contains unsupported characters")
        String description,

        @Schema(description = "Counterparty IBAN; spaces removed and upper-cased. Validated for country, "
                + "length, format and checksum only, which does not prove the account exists",
                example = "DE89370400440532013000", minLength = 15, maxLength = 34)
        @NotBlank @Iban
        String counterpartyIban) {

    public CreateTransactionRequest {
        currency = InputNormalizer.trimUpper(currency);
        description = InputNormalizer.text(description);
        counterpartyIban = InputNormalizer.removeWhitespaceUpper(counterpartyIban);
    }
}
