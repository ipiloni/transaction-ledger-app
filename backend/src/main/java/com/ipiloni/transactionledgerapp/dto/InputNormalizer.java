package com.ipiloni.transactionledgerapp.dto;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Input normalization applied by request records before Bean Validation runs, so validation,
 * storage, comparisons and idempotency hashes all see one canonical form of the same input.
 */
final class InputNormalizer {

    /** Compiled once: String.replaceAll would recompile the regex on every request. */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private InputNormalizer() {
    }

    /**
     * Free text: Unicode NFC, then trimmed. The same visible text can arrive composed ("é" = U+00E9)
     * or decomposed ("e" + U+0301) depending on the client; NFC makes both identical, which keeps
     * length limits, stored values and idempotency hashes consistent. NFC never changes meaning.
     */
    static String text(String value) {
        return value == null ? null : nfc(value).strip();
    }

    /**
     * Passwords: Unicode NFKC as recommended by NIST SP 800-63B, so a password typed on another
     * device or keyboard layout still matches. Not trimmed: spaces are part of a password.
     */
    static String password(String value) {
        return value == null ? null : normalize(value, Normalizer.Form.NFKC);
    }

    static String trimUpper(String value) {
        return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
    }

    static String trimLower(String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }

    /** Removes every whitespace character (IBANs are often written in groups of four). */
    static String removeWhitespaceUpper(String value) {
        return value == null ? null : WHITESPACE.matcher(value).replaceAll("").toUpperCase(Locale.ROOT);
    }

    private static String nfc(String value) {
        return normalize(value, Normalizer.Form.NFC);
    }

    /** The quick check returns immediately for text that is already normalized (all ASCII, typically). */
    private static String normalize(String value, Normalizer.Form form) {
        return Normalizer.isNormalized(value, form) ? value : Normalizer.normalize(value, form);
    }
}
