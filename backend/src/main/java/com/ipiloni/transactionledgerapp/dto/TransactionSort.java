package com.ipiloni.transactionledgerapp.dto;

import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.springframework.data.domain.Sort.Order.asc;
import static org.springframework.data.domain.Sort.Order.desc;

/**
 * Whitelisted sort options for the history endpoint, in the familiar "field,direction" format.
 * <p>
 * Ordering by amount compares what each transaction did to the balance (received money is positive,
 * sent money negative), and only within one currency: 120 USD is neither more nor less than 100 EUR
 * without an exchange rate, so the rows come grouped by currency (alphabetically) and ordered inside it.
 * <p>
 * Every order ends in a full tiebreaker (newest first, then the unique id), so equal amounts read in date
 * order and pagination is deterministic.
 */
public enum TransactionSort {

    CREATED_AT_DESC("createdAt,desc", Sort.by(desc("createdAt"), desc("id"))),
    CREATED_AT_ASC("createdAt,asc", Sort.by(asc("createdAt"), asc("id"))),
    AMOUNT_DESC("amount,desc", Sort.by(asc("currency"), desc("signedAmount"), desc("createdAt"), desc("id"))),
    AMOUNT_ASC("amount,asc", Sort.by(asc("currency"), asc("signedAmount"), desc("createdAt"), desc("id")));

    public static final String DEFAULT = "createdAt,desc";

    private final String value;
    private final Sort sort;

    TransactionSort(String value, Sort sort) {
        this.value = value;
        this.sort = sort;
    }

    public String value() {
        return value;
    }

    public Sort toSort() {
        return sort;
    }

    public static Optional<TransactionSort> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String candidate = raw.strip();
        return Arrays.stream(values()).filter(sort -> sort.value.equalsIgnoreCase(candidate)).findFirst();
    }

    public static String allowedValues() {
        return Arrays.stream(values()).map(TransactionSort::value).collect(Collectors.joining(", "));
    }
}
