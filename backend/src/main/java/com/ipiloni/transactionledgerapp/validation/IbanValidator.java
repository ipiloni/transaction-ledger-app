package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.regex.Pattern;

/**
 * Checks, cheapest first, so most invalid input is rejected early:
 * <ol>
 *   <li>the country issues IBANs and the length matches it ({@link IbanRegistry}, one array read);</li>
 *   <li>the general format (same rule as the database constraint);</li>
 *   <li>the ISO 7064 mod-97 checksum.</li>
 * </ol>
 * Expects an already normalized value (no spaces, upper case).
 */
public class IbanValidator implements ConstraintValidator<Iban, String> {

    /** Same rule as the ck_transactions_iban_format database constraint. */
    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true; // presence is @NotBlank's job, so the client gets one clear message
        }
        return IbanRegistry.hasRegisteredLength(value) && FORMAT.matcher(value).matches() && hasValidChecksum(value);
    }

    /**
     * ISO 13616 / ISO 7064 mod-97: the first 4 chars are moved to the end and letters become 10..35.
     * Walks the string in that rotated order instead of building it, so nothing is allocated.
     */
    static boolean hasValidChecksum(String iban) {
        int length = iban.length();
        int remainder = 0;
        for (int i = 0; i < length; i++) {
            int digitValue = Character.digit(iban.charAt((i + 4) % length), 36);
            remainder = digitValue > 9
                    ? (remainder * 100 + digitValue) % 97
                    : (remainder * 10 + digitValue) % 97;
        }
        return remainder == 1;
    }
}
