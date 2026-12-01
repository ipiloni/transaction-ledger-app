package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.regex.Pattern;

public class IbanValidator implements ConstraintValidator<Iban, String> {

    /** Same rule as the ck_transactions_iban_format database constraint. */
    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true; // presence is @NotBlank's job, so the client gets one clear message
        }
        return FORMAT.matcher(value).matches() && hasValidChecksum(value);
    }

    /** ISO 13616 / ISO 7064 mod-97: move the first 4 chars to the end, letters become 10..35. */
    static boolean hasValidChecksum(String iban) {
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int digitValue = Character.digit(rearranged.charAt(i), 36);
            remainder = digitValue > 9
                    ? (remainder * 100 + digitValue) % 97
                    : (remainder * 10 + digitValue) % 97;
        }
        return remainder == 1;
    }
}
