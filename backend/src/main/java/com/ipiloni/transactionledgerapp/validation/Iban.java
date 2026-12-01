package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Basic international IBAN check: structure (country code, check digits, 11-30 alphanumerics,
 * 15-34 chars total) plus the ISO 7064 mod-97 checksum. Expects an already normalized value
 * (no spaces, upper case). A valid IBAN is not proof that the bank account exists or is active.
 * {@code null} is considered valid; combine with {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = IbanValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface Iban {

    String message() default "must be a valid IBAN";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
