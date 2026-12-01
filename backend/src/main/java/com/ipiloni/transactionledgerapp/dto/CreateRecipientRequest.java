package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.validation.Iban;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Counterparty to save as a recipient")
public record CreateRecipientRequest(
        @Schema(description = "Display name; Unicode NFC-normalized and trimmed", example = "Northside Lettings",
                maxLength = 100)
        @NotBlank @Size(max = 100)
        @Pattern(regexp = ValidationPatterns.FREE_TEXT, message = "contains unsupported characters")
        String name,

        @Schema(description = "Spaces removed and upper-cased; validated like any counterparty IBAN",
                example = "GB82WEST12345698765432", minLength = 15, maxLength = 34)
        @NotBlank @Iban
        String iban) {

    public CreateRecipientRequest {
        name = InputNormalizer.text(name);
        iban = InputNormalizer.removeWhitespaceUpper(iban);
    }
}
