package com.ipiloni.transactionledgerapp.validation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;

/**
 * The most common passwords (resources/security/common-passwords.txt, 100k from Have I Been Pwned via
 * the UK NCSC). Lookups are O(1): entries are stored as 64-bit hashes in a primitive open-addressing
 * table instead of a {@code HashSet<String>}, and checking an already-normalized (e.g. ASCII) password
 * allocates nothing.
 *
 * <p>Only entries that the password policy would otherwise accept are loaded (OWASP ASVS 2.1.7:
 * "breached passwords which match the system's password policy"): anything shorter than
 * {@link PasswordRules#MIN_LENGTH} is already rejected by length, so storing it would only waste memory.
 *
 * <p>A 64-bit hash collision could only make an uncommon password look common (probability ~1e-14
 * per check); the user would simply be asked for another one. It can never let a common one through.
 */
public final class CommonPasswords {

    static final String RESOURCE = "/security/common-passwords.txt";
    private static final long EMPTY = 0L;
    private static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private static final CommonPasswords INSTANCE = loadFromClasspath();

    private final long[] table;
    private final int mask;
    private final int size;

    private CommonPasswords(long[] table, int size) {
        this.table = table;
        this.mask = table.length - 1;
        this.size = size;
    }

    /** True if the password, once normalized, is one of the common passwords. */
    public static boolean isCommon(String password) {
        return INSTANCE.contains(password);
    }

    /** Number of policy-eligible entries in the shipped list (reported in the README). */
    public static int loadedCount() {
        return INSTANCE.size;
    }

    /** Entries in this table. */
    int size() {
        return size;
    }

    boolean contains(String password) {
        if (password == null) {
            return false;
        }
        long hash = hash(normalize(password));
        for (int slot = (int) hash & mask; ; slot = (slot + 1) & mask) {
            long stored = table[slot];
            if (stored == EMPTY) {
                return false;
            }
            if (stored == hash) {
                return true;
            }
        }
    }

    static CommonPasswords of(Iterable<String> candidates) {
        long[] hashes = new long[16];
        int count = 0;
        for (String candidate : candidates) {
            String normalized = normalize(candidate);
            if (!isEligible(normalized)) {
                continue;
            }
            if (count == hashes.length) {
                hashes = Arrays.copyOf(hashes, count * 2);
            }
            hashes[count++] = hash(normalized);
        }
        // Power-of-two capacity, at least twice the entries: probes stay short and the table never fills.
        int capacity = Integer.highestOneBit(Math.max(16, count * 2 - 1)) << 1;
        long[] table = new long[capacity];
        int distinct = 0;
        for (int i = 0; i < count; i++) {
            if (insert(table, hashes[i])) {
                distinct++;
            }
        }
        return new CommonPasswords(table, distinct);
    }

    private static boolean insert(long[] table, long hash) {
        int mask = table.length - 1;
        for (int slot = (int) hash & mask; ; slot = (slot + 1) & mask) {
            if (table[slot] == EMPTY) {
                table[slot] = hash;
                return true;
            }
            if (table[slot] == hash) {
                return false; // duplicate after normalization
            }
        }
    }

    /**
     * Same normalization as login/registration (NFKC). Case is folded later, per character, inside
     * {@link #hash}, so "PASSWORD" matches "password" without allocating a lower-cased copy.
     * Already-normalized input (all ASCII, typically) is returned as is.
     */
    static String normalize(String password) {
        return Normalizer.isNormalized(password, Normalizer.Form.NFKC)
                ? password
                : Normalizer.normalize(password, Normalizer.Form.NFKC);
    }

    private static boolean isEligible(String normalized) {
        int length = normalized.length();
        return length >= PasswordRules.MIN_LENGTH && length <= PasswordRules.MAX_LENGTH
                && normalized.getBytes(StandardCharsets.UTF_8).length <= PasswordRules.MAX_UTF8_BYTES;
    }

    /** FNV-1a 64 over the case-folded UTF-16 chars; never returns the EMPTY marker. */
    static long hash(String value) {
        long hash = FNV_OFFSET_BASIS;
        for (int i = 0; i < value.length(); i++) {
            hash ^= Character.toLowerCase(value.charAt(i));
            hash *= FNV_PRIME;
        }
        return hash == EMPTY ? 1L : hash;
    }

    private static CommonPasswords loadFromClasspath() {
        try (InputStream stream = CommonPasswords.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing classpath resource " + RESOURCE);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return of(reader.lines().filter(line -> !line.isEmpty()).toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
