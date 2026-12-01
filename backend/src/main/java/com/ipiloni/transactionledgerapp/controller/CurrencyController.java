package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.CurrencyResponse;
import com.ipiloni.transactionledgerapp.validation.IsoCurrencyValidator;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.Currency;
import java.util.List;

/** Serves the same allowlist the request validator enforces, computed once (it never changes at runtime). */
@RestController
public class CurrencyController implements CurrencyApi {

    private static final List<CurrencyResponse> SUPPORTED = IsoCurrencyValidator.supportedCodes().stream()
            .sorted(Comparator.naturalOrder())
            .map(code -> new CurrencyResponse(code, Currency.getInstance(code).getDefaultFractionDigits()))
            .toList();

    @Override
    public List<CurrencyResponse> list() {
        return SUPPORTED;
    }
}
