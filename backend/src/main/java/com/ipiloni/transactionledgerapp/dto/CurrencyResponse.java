package com.ipiloni.transactionledgerapp.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A currency the ledger accepts")
public record CurrencyResponse(
        @Schema(description = "ISO 4217 code", example = "EUR") String code,
        @Schema(description = "Maximum decimal places an amount may have", example = "2") int minorUnits) {
}
