package com.ipiloni.transactionledgerapp.validation;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class FieldValidatorTest {

    private final IbanValidator ibanValidator = new IbanValidator();
    private final IsoCurrencyValidator currencyValidator = new IsoCurrencyValidator();

    @ParameterizedTest
    @ValueSource(strings = {"DE89370400440532013000", "GB82WEST12345698765432", "FR1420041010050500013M02606",
            "NL91ABNA0417164300", "NO9386011117947", "MT84MALT011000012345MTLCAST001S", "ES9121000418450200051332"})
    void validIbans(String iban) {
        assertThat(ibanValidator.isValid(iban, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DE88370400440532013000",            // checksum
            "89370400440532013000",              // missing country code
            "D189370400440532013000",            // digit in country code
            "DE8937040044053201300!",            // invalid character
            "DE89 3704 0044 0532 0130 00",       // spaces are removed before validation, never here
            "de89370400440532013000",            // lower case is normalized before validation
            "DE8937040044",                      // too short
            "DE89370400440532013000123456789012" // too long
    })
    void invalidIbans(String iban) {
        assertThat(ibanValidator.isValid(iban, null)).isFalse();
    }

    /** Builds an IBAN with correct mod-97 check digits, so only the country/length rule can reject it. */
    private static String withValidChecksum(String country, String bban) {
        String probe = country + "00" + bban;
        int remainder = 0;
        String rearranged = probe.substring(4) + probe.substring(0, 4);
        for (char c : rearranged.toCharArray()) {
            int value = Character.digit(c, 36);
            remainder = value > 9 ? (remainder * 100 + value) % 97 : (remainder * 10 + value) % 97;
        }
        return country + String.format("%02d", 98 - remainder) + bban;
    }

    @org.junit.jupiter.api.Test
    void checksumIsCorrectButLengthDoesNotMatchTheCountry() {
        String germanWithOneExtraDigit = withValidChecksum("DE", "3704004405320130001"); // 23 chars, DE needs 22
        assertThat(IbanValidator.hasValidChecksum(germanWithOneExtraDigit)).isTrue();
        assertThat(ibanValidator.isValid(germanWithOneExtraDigit, null)).isFalse();

        String germanOk = withValidChecksum("DE", "370400440532013000");
        assertThat(ibanValidator.isValid(germanOk, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"US", "CA", "AR", "XX", "ZZ"})
    void countriesOutsideTheIbanRegistryAreRejected(String country) {
        String iban = withValidChecksum(country, "370400440532013000");
        assertThat(IbanValidator.hasValidChecksum(iban)).isTrue();
        assertThat(ibanValidator.isValid(iban, null)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void registryLengthsFitTheGeneralFormat() {
        assertThat(IbanValidator.LENGTH_BY_COUNTRY).allSatisfy((country, length) -> {
            assertThat(country).matches("[A-Z]{2}");
            assertThat(length).isBetween(15, 34);
        });
        assertThat(IbanValidator.hasRegisteredLength("D")).isFalse();
        assertThat(IbanValidator.hasRegisteredLength("d989370400440532013000")).isFalse();
        assertThat(IbanValidator.hasRegisteredLength("1E89370400440532013000")).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void absentIbanIsLeftToNotBlank(String iban) {
        assertThat(ibanValidator.isValid(iban, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"EUR", "USD", "JPY", "KWD", "GBP", "CHF", "CLF"})
    void supportedCurrencies(String code) {
        assertThat(currencyValidator.isValid(code, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"XYZ", "eur", "EU", "EURO", " EUR", "XAU", "XXX", "XTS", "XDR", "E1R",
            "DEM", "FRF", "ITL", "ESP", "VEB", "ZWD", "YUM"})
    void unsupportedCurrencies(String code) {
        assertThat(currencyValidator.isValid(code, null)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void everySupportedCurrencyIsKnownToTheJvmWithMinorUnits() {
        assertThat(IsoCurrencyValidator.SUPPORTED).allSatisfy(code ->
                assertThat(java.util.Currency.getInstance(code).getDefaultFractionDigits()).isNotNegative());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void absentCurrencyIsLeftToNotBlank(String code) {
        assertThat(currencyValidator.isValid(code, null)).isTrue();
        assertThat(IsoCurrencyValidator.supported(code)).isEmpty();
    }
}
