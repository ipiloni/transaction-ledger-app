package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Currency;
import java.util.Optional;
import java.util.regex.Pattern;

public class IsoCurrencyValidator implements ConstraintValidator<IsoCurrency, String> {

    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{3}$");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true; // presence is @NotBlank's job
        }
        return supported(value).isPresent();
    }

    /** Returns the currency only if the code is a well-formed, supported ISO 4217 code. */
    public static Optional<Currency> supported(String code) {
        if (code == null || !FORMAT.matcher(code).matches()) {
            return Optional.empty();
        }
        try {
            Currency currency = Currency.getInstance(code);
            return currency.getDefaultFractionDigits() < 0 ? Optional.empty() : Optional.of(currency);
        } catch (IllegalArgumentException unknownCode) {
            return Optional.empty();
        }
    }
}
