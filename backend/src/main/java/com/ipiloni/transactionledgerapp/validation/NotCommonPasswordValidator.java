package com.ipiloni.transactionledgerapp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class NotCommonPasswordValidator implements ConstraintValidator<NotCommonPassword, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || !CommonPasswords.isCommon(value);
    }
}
