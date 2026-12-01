package com.ipiloni.transactionledgerapp.dto;

/** Whitelist patterns shared by request DTOs and request parameters. */
public final class ValidationPatterns {

    /** Letters, combining marks, digits, punctuation, symbols and plain spaces. No control characters. */
    public static final String FREE_TEXT = "^[\\p{L}\\p{M}\\p{N}\\p{P}\\p{S}\\p{Zs}]*$";

    /** Any character except Unicode control characters (rejects NUL bytes, CR/LF, etc.). */
    public static final String NO_CONTROL_CHARS = "^\\P{Cc}*$";

    /** A person's name: starts with a letter; then letters, marks, spaces, apostrophes, dots and hyphens. */
    public static final String PERSON_NAME = "^[\\p{L}][\\p{L}\\p{M}\\p{Zs}'.-]*$";

    /** Pragmatic ASCII email shape; stricter than Hibernate's default @Email. */
    public static final String EMAIL =
            "^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,63}$";

    /** Client-generated idempotency key, e.g. a UUID. */
    public static final String IDEMPOTENCY_KEY = "^[A-Za-z0-9_-]{8,64}$";

    private ValidationPatterns() {
    }
}
