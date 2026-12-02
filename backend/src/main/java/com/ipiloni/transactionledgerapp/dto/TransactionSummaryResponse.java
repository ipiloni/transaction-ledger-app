package com.ipiloni.transactionledgerapp.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Money received and sent in a period, one entry per currency (amounts in different currencies are
 * never added together). Currencies are ordered by the volume that moved, largest first.
 */
@Schema(description = "Totals received and sent in a period, per currency")
public record TransactionSummaryResponse(
        @Schema(description = "Inclusive lower bound, or null when open", example = "2026-12-01T00:00:00Z",
                nullable = true) Instant from,
        @Schema(description = "Inclusive upper bound, or null when open", example = "2026-12-31T23:59:59Z",
                nullable = true) Instant to,
        List<CurrencyTotals> currencies) {

    /** Named "...Response" in the contract so its fields are published as required, like every response. */
    @Schema(name = "CurrencyTotalsResponse", description = "Totals of one currency")
    public record CurrencyTotals(
            @Schema(example = "EUR") String currency,
            @Schema(description = "Sum of CREDIT amounts", example = "2850.00", type = "number", format = "decimal")
            BigDecimal received,
            @Schema(description = "Sum of DEBIT amounts", example = "1342.25", type = "number", format = "decimal")
            BigDecimal sent,
            @Schema(description = "Number of CREDIT transactions", example = "1") long receivedCount,
            @Schema(description = "Number of DEBIT transactions", example = "6") long sentCount) {
    }
}
