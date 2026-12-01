package com.ipiloni.transactionledgerapp.dto;

import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Whitelisted sort options for the history endpoint, in the familiar "field,direction" format.
 * The unique id is always appended as a tiebreaker so pagination is deterministic.
 */
public enum TransactionSort {

    CREATED_AT_DESC("createdAt,desc", Sort.Direction.DESC, "createdAt"),
    CREATED_AT_ASC("createdAt,asc", Sort.Direction.ASC, "createdAt"),
    AMOUNT_DESC("amount,desc", Sort.Direction.DESC, "amount"),
    AMOUNT_ASC("amount,asc", Sort.Direction.ASC, "amount");

    public static final String DEFAULT = "createdAt,desc";

    private final String value;
    private final Sort.Direction direction;
    private final String property;

    TransactionSort(String value, Sort.Direction direction, String property) {
        this.value = value;
        this.direction = direction;
        this.property = property;
    }

    public String value() {
        return value;
    }

    public Sort toSort() {
        return Sort.by(direction, property).and(Sort.by(direction, "id"));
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
