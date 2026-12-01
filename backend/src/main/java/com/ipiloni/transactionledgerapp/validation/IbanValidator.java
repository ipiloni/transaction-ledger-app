package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks, cheapest first: the country is in the IBAN registry and the length matches that country,
 * then the general format, then the mod-97 checksum (computed without allocating).
 */
public class IbanValidator implements ConstraintValidator<Iban, String> {

    /** Same rule as the ck_transactions_iban_format database constraint. */
    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    /**
     * IBAN length per country, from the SWIFT IBAN registry (ISO 13616). Countries outside the
     * registry do not issue IBANs, so their codes are rejected.
     */
    static final Map<String, Integer> LENGTH_BY_COUNTRY = Map.ofEntries(
            Map.entry("AD", 24), Map.entry("AE", 23), Map.entry("AL", 28), Map.entry("AT", 20),
            Map.entry("AZ", 28), Map.entry("BA", 20), Map.entry("BE", 16), Map.entry("BG", 22),
            Map.entry("BH", 22), Map.entry("BI", 27), Map.entry("BR", 29), Map.entry("BY", 28),
            Map.entry("CH", 21), Map.entry("CR", 22), Map.entry("CY", 28), Map.entry("CZ", 24),
            Map.entry("DE", 22), Map.entry("DJ", 27), Map.entry("DK", 18), Map.entry("DO", 28),
            Map.entry("EE", 20), Map.entry("EG", 29), Map.entry("ES", 24), Map.entry("FI", 18),
            Map.entry("FK", 18), Map.entry("FO", 18), Map.entry("FR", 27), Map.entry("GB", 22),
            Map.entry("GE", 22), Map.entry("GI", 23), Map.entry("GL", 18), Map.entry("GR", 27),
            Map.entry("GT", 28), Map.entry("HR", 21), Map.entry("HU", 28), Map.entry("IE", 22),
            Map.entry("IL", 23), Map.entry("IQ", 23), Map.entry("IS", 26), Map.entry("IT", 27),
            Map.entry("JO", 30), Map.entry("KW", 30), Map.entry("KZ", 20), Map.entry("LB", 28),
            Map.entry("LC", 32), Map.entry("LI", 21), Map.entry("LT", 20), Map.entry("LU", 20),
            Map.entry("LV", 21), Map.entry("LY", 25), Map.entry("MC", 27), Map.entry("MD", 24),
            Map.entry("ME", 22), Map.entry("MK", 19), Map.entry("MN", 20), Map.entry("MR", 27),
            Map.entry("MT", 31), Map.entry("MU", 30), Map.entry("NI", 28), Map.entry("NL", 18),
            Map.entry("NO", 15), Map.entry("OM", 23), Map.entry("PK", 24), Map.entry("PL", 28),
            Map.entry("PS", 29), Map.entry("PT", 25), Map.entry("QA", 29), Map.entry("RO", 24),
            Map.entry("RS", 22), Map.entry("RU", 33), Map.entry("SA", 24), Map.entry("SC", 31),
            Map.entry("SD", 18), Map.entry("SE", 24), Map.entry("SI", 19), Map.entry("SK", 24),
            Map.entry("SM", 27), Map.entry("SO", 23), Map.entry("ST", 25), Map.entry("SV", 28),
            Map.entry("TL", 23), Map.entry("TN", 24), Map.entry("TR", 26), Map.entry("UA", 29),
            Map.entry("VA", 22), Map.entry("VG", 24), Map.entry("XK", 20), Map.entry("YE", 30));

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true; // presence is @NotBlank's job, so the client gets one clear message
        }
        return hasRegisteredLength(value) && FORMAT.matcher(value).matches() && hasValidChecksum(value);
    }

    /** LENGTH_BY_COUNTRY flattened to a [letter][letter] table: one array read per request, no allocation. */
    private static final byte[] LENGTH_TABLE = new byte[26 * 26];

    static {
        LENGTH_BY_COUNTRY.forEach((country, length) ->
                LENGTH_TABLE[(country.charAt(0) - 'A') * 26 + (country.charAt(1) - 'A')] = length.byteValue());
    }

    static boolean hasRegisteredLength(String iban) {
        if (iban.length() < 2) {
            return false;
        }
        int first = iban.charAt(0) - 'A';
        int second = iban.charAt(1) - 'A';
        if (first < 0 || first > 25 || second < 0 || second > 25) {
            return false;
        }
        return LENGTH_TABLE[first * 26 + second] == iban.length();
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
