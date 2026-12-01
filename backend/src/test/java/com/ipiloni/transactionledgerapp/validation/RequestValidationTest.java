package com.ipiloni.transactionledgerapp.validation;

import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Bean Validation rules and normalization of request DTOs, without Spring. */
class RequestValidationTest {

    private static final String IBAN = "DE89370400440532013000";
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static CreateTransactionRequest tx(String amount, String currency, String description, String iban) {
        return new CreateTransactionRequest(TransactionDirection.DEBIT, amount == null ? null : new BigDecimal(amount),
                currency, description, iban);
    }

    private static Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    @Test
    void validRequestHasNoViolations() {
        assertThat(invalidFields(tx("1250.50", "EUR", "Monthly rent payment", IBAN))).isEmpty();
    }

    @Test
    void requestIsNormalizedBeforeValidation() {
        CreateTransactionRequest request = tx("1", "  usd ", "  Rent  ", " gb82 west 1234\t5698 7654 32 ");
        assertThat(request.currency()).isEqualTo("USD");
        assertThat(request.description()).isEqualTo("Rent");
        assertThat(request.counterpartyIban()).isEqualTo("GB82WEST12345698765432");
        assertThat(invalidFields(request)).isEmpty();
        assertThat(tx(null, null, null, null).currency()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-0.01", "-100", "1234567890123456", "0.00001"})
    void invalidAmounts(String amount) {
        assertThat(invalidFields(tx(amount, "EUR", "x", IBAN))).containsExactly("amount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0001", "0.01", "999999999999999.9999", "1E+3"})
    void boundaryAmountsAreValid(String amount) {
        assertThat(invalidFields(tx(amount, "EUR", "x", IBAN))).isEmpty();
    }

    @Test
    void missingFieldsAreAllReported() {
        assertThat(invalidFields(new CreateTransactionRequest(null, null, null, null, null)))
                .containsExactlyInAnyOrder("direction", "amount", "currency", "description", "counterpartyIban");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "a\u0000b", "line\nbreak", "bell\u0007"})
    void invalidDescriptions(String description) {
        assertThat(invalidFields(tx("1", "EUR", description, IBAN))).containsExactly("description");
    }

    @Test
    void descriptionLengthAndCharacterSet() {
        assertThat(invalidFields(tx("1", "EUR", "a".repeat(255), IBAN))).isEmpty();
        assertThat(invalidFields(tx("1", "EUR", "a".repeat(256), IBAN))).containsExactly("description");
        assertThat(invalidFields(tx("1", "EUR", "Zahlung für Müller – 東京 ☕ €50 (rent) #42", IBAN))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jane@example.com", "first.last+tag@sub.example.co.uk"})
    void validEmails(String email) {
        assertThat(invalidFields(new RegisterRequest(email, "correct-horse-battery"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain", "a@b", "@example.com", "jane@", "jane@@example.com", "jane doe@example.com",
            "jane@example..com"})
    void invalidEmails(String email) {
        assertThat(invalidFields(new RegisterRequest(email, "correct-horse-battery"))).contains("email");
    }

    @Test
    void emailIsTrimmedAndLowerCased() {
        assertThat(new RegisterRequest("  Jane@Example.COM ", "x").email()).isEqualTo("jane@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "eleven-char", "tab\tin-the-password"})
    void weakOrInvalidPasswords(String password) {
        assertThat(invalidFields(new RegisterRequest("jane@example.com", password))).containsExactly("password");
    }

    @Test
    void sortWhitelist() {
        assertThat(TransactionSort.parse(" createdAt,DESC ")).contains(TransactionSort.CREATED_AT_DESC);
        assertThat(TransactionSort.parse("amount,asc")).contains(TransactionSort.AMOUNT_ASC);
        assertThat(TransactionSort.parse("password,asc")).isEmpty();
        assertThat(TransactionSort.parse(null)).isEmpty();
        assertThat(TransactionSort.allowedValues()).isEqualTo("createdAt,desc, createdAt,asc, amount,desc, amount,asc");
    }
}
