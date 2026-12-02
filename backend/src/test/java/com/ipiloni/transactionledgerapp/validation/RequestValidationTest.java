package com.ipiloni.transactionledgerapp.validation;

import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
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
        assertThat(invalidFields(new RegisterRequest("Jane Doe", email, "correct-horse-battery"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain", "a@b", "@example.com", "jane@", "jane@@example.com", "jane doe@example.com",
            "jane@example..com"})
    void invalidEmails(String email) {
        assertThat(invalidFields(new RegisterRequest("Jane Doe", email, "correct-horse-battery"))).contains("email");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Jo", "Jane Doe", "Ignacio Piloni", "María José O'Neil-Peña", "Zoë Ş. Ünal", "東京 太郎"})
    void validFullNames(String fullName) {
        assertThat(invalidFields(new RegisterRequest(fullName, "jane@example.com", "correct-horse-battery"))).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "J", "-Jane", "Jane1", "Jane <script>", "Jane;DROP"})
    void invalidFullNames(String fullName) {
        assertThat(invalidFields(new RegisterRequest(fullName, "jane@example.com", "correct-horse-battery")))
                .containsExactly("fullName");
    }

    @Test
    void fullNameIsLimitedTo100CharactersAndTrimmed() {
        assertThat(invalidFields(new RegisterRequest("a".repeat(100), "jane@example.com", "correct-horse-battery")))
                .isEmpty();
        assertThat(invalidFields(new RegisterRequest("a".repeat(101), "jane@example.com", "correct-horse-battery")))
                .containsExactly("fullName");
        assertThat(new RegisterRequest("  Jane Doe  ", "a@b.cc", "x").fullName()).isEqualTo("Jane Doe");
    }

    @Test
    void emailIsTrimmedAndLowerCased() {
        assertThat(new RegisterRequest("Jane Doe", "  Jane@Example.COM ", "x").email()).isEqualTo("jane@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "eleven-char", "tab\tin-the-password"})
    void weakOrInvalidPasswords(String password) {
        assertThat(invalidFields(new RegisterRequest("Jane Doe", "jane@example.com", password))).containsExactly("password");
    }

    // ----------------------------------------------------------- Unicode normalization

    private static final String COMPOSED = "Café crème";            // é and è as single code points
    private static final String DECOMPOSED = "Café crème";        // e + combining accents

    @Test
    void descriptionsAreNormalizedToNfcSoBothEncodingsAreIdentical() {
        assertThat(COMPOSED).isNotEqualTo(DECOMPOSED); // different code points, same visible text
        CreateTransactionRequest composed = tx("1", "EUR", COMPOSED, IBAN);
        CreateTransactionRequest decomposed = tx("1", "EUR", "  " + DECOMPOSED + "  ", IBAN);

        assertThat(decomposed.description()).isEqualTo(composed.description()).isEqualTo(COMPOSED);
    }

    @Test
    void lengthLimitCountsNormalizedCharacters() {
        // 255 visible characters, 510 code units when decomposed: accepted once normalized.
        String decomposed = "é".repeat(255);
        assertThat(decomposed).hasSize(510);
        assertThat(invalidFields(tx("1", "EUR", decomposed, IBAN))).isEmpty();
        assertThat(invalidFields(tx("1", "EUR", "é".repeat(256), IBAN))).containsExactly("description");
    }

    @Test
    void nfcDoesNotAlterMeaning() {
        // Compatibility characters keep their identity in descriptions (NFKC would turn "m²" into "m2").
        assertThat(tx("1", "EUR", "10 m² ﬁle", IBAN).description()).isEqualTo("10 m² ﬁle");
    }

    @Test
    void passwordsAreNfkcNormalizedButNotTrimmed() {
        RegisterRequest composed = new RegisterRequest("Jane Doe", "a@b.cc", " Contraseña-segura ");
        RegisterRequest decomposed = new RegisterRequest("Jane Doe", "a@b.cc", " Contraseña-segura ");
        RegisterRequest fullWidth = new RegisterRequest("Jane Doe", "a@b.cc", "ｐａｓｓｗｏｒｄ-123456");

        assertThat(decomposed.password()).isEqualTo(composed.password()).startsWith(" ").endsWith(" ");
        assertThat(fullWidth.password()).isEqualTo("password-123456");
        assertThat(new LoginRequest("a@b.cc", " Contraseña-segura ").password())
                .isEqualTo(composed.password());
    }

    @Test
    void asciiInputIsReturnedUnchanged() {
        String ascii = "Monthly rent payment";
        assertThat(tx("1", "EUR", ascii, IBAN).description()).isSameAs(ascii);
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
