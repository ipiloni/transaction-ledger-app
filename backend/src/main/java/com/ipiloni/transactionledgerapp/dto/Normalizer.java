package com.ipiloni.transactionledgerapp.dto;

import java.util.Locale;

/** Input normalization applied by request records before Bean Validation runs. */
final class Normalizer {

    private Normalizer() {
    }

    static String trim(String value) {
        return value == null ? null : value.strip();
    }

    static String trimUpper(String value) {
        return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
    }

    static String trimLower(String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }

    /** Removes every whitespace character (IBANs are often written in groups of four). */
    static String removeWhitespaceUpper(String value) {
        return value == null ? null : value.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}
