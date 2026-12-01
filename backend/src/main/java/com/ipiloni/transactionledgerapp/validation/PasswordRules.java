package com.ipiloni.transactionledgerapp.validation;

/** The password policy limits, defined once and shared by DTO constraints, services and the common-password list. */
public final class PasswordRules {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 72;
    /** BCrypt only uses the first 72 bytes; longer passwords are rejected, never silently truncated. */
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordRules() {
    }
}
