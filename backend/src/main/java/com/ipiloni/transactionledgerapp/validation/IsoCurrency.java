package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Active ISO 4217 currency code supported by the ledger (see {@code IsoCurrencyValidator.SUPPORTED}).
 * Withdrawn currencies (DEM, FRF...) and units without minor units (XAU, XTS, XXX) are rejected.
 * {@code null} is considered valid; combine with {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = IsoCurrencyValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface IsoCurrency {

    String message() default "must be a supported ISO 4217 currency code";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
