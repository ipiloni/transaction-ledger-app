package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Currency;
import java.util.Optional;
import java.util.Set;

public class IsoCurrencyValidator implements ConstraintValidator<IsoCurrency, String> {

    /**
     * Currencies this ledger accepts: active ISO 4217 codes only. The JVM still knows withdrawn
     * currencies (DEM, FRF, ITL, VEB...) and units without minor units (XAU, XDR), so its list alone
     * is not a safe allowlist. Adding a currency is a product decision and is reviewed like code.
     */
    static final Set<String> SUPPORTED = Set.of(
            // Europe
            "EUR", "GBP", "CHF", "SEK", "NOK", "DKK", "ISK", "PLN", "CZK", "HUF", "RON", "RSD", "TRY", "UAH",
            // Americas
            "USD", "CAD", "MXN", "BRL", "ARS", "CLP", "CLF", "COP", "PEN", "UYU", "PYG", "BOB",
            // Asia-Pacific
            "JPY", "CNY", "HKD", "SGD", "KRW", "TWD", "INR", "IDR", "MYR", "THB", "PHP", "VND", "AUD", "NZD",
            // Middle East and Africa
            "AED", "SAR", "QAR", "KWD", "BHD", "OMR", "JOD", "ILS", "EGP", "MAD", "ZAR", "NGN", "KES");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true; // presence is @NotBlank's job
        }
        return supported(value).isPresent();
    }

    /** Returns the currency only if the code is a well-formed, supported ISO 4217 code. */
    /** The allowlist itself (immutable), for clients that need to offer the same choices. */
    public static Set<String> supportedCodes() {
        return SUPPORTED;
    }

    public static Optional<Currency> supported(String code) {
        return code != null && SUPPORTED.contains(code) ? Optional.of(Currency.getInstance(code)) : Optional.empty();
    }
}
