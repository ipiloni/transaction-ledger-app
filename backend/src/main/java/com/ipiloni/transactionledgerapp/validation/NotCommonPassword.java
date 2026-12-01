package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rejects passwords found in the common-password list ({@link CommonPasswords}), case-insensitively.
 * {@code null} is considered valid; combine with {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = NotCommonPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotCommonPassword {

    String message() default "is too common, choose another one";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
