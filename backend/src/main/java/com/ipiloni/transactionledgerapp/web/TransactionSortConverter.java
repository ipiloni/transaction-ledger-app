package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** Binds the {@code sort} query parameter; unknown values become a 400 INVALID_PARAMETER. */
@Component
public class TransactionSortConverter implements Converter<String, TransactionSort> {

    @Override
    public TransactionSort convert(String source) {
        return TransactionSort.parse(source).orElseThrow(() -> new IllegalArgumentException(
                "must be one of: " + TransactionSort.allowedValues()));
    }
}
