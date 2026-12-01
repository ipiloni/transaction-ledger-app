package com.ipiloni.transactionledgerapp.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class CommonPasswordsTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"qwerty123456", "q1w2e3r4t5y6", "1qaz2wsx3edc", "1q2w3e4r5t6y"})
    void commonPasswordsThatPassTheLengthRuleAreRejected(String password) {
        assertThat(CommonPasswords.isCommon(password)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"QWERTY123456", "Qwerty123456", "ｑｗｅｒｔｙ１２３４５６"}) // case and full-width (NFKC)
    void variantsOfACommonPasswordAreRejectedToo(String password) {
        assertThat(CommonPasswords.isCommon(password)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"correct-horse-battery", "Zahlung-für-Müller-42", "qwerty1234567x"})
    void uncommonPasswordsAreAccepted(String password) {
        assertThat(CommonPasswords.isCommon(password)).isFalse();
    }

    @Test
    void onlyEntriesTheLengthPolicyWouldAcceptAreLoaded() {
        // "password" is in every common list but already fails the 12-character minimum, so it is not stored.
        assertThat(CommonPasswords.isCommon("password")).isFalse();
        assertThat(CommonPasswords.of(List.of("password", "123456", "a".repeat(73))).size()).isZero();
        // ~100k entries, of which about 1.2k are 12-72 characters long.
        assertThat(CommonPasswords.loadedCount()).isBetween(1_000, 2_000);
    }

    @Test
    void duplicatesAfterNormalizationAreStoredOnce() {
        CommonPasswords table = CommonPasswords.of(List.of("Qwerty123456", "qwerty123456", "ＱＷＥＲＴＹ123456"));
        assertThat(table.size()).isEqualTo(1);
        assertThat(table.contains("qWeRtY123456")).isTrue();
    }

    @Test
    void probingFindsEveryEntryAndNothingElse() {
        // Many entries in a small table force collisions on the slot index, exercising linear probing.
        List<String> entries = IntStream.range(0, 500).mapToObj(i -> "entry-password-" + i).toList();
        CommonPasswords table = CommonPasswords.of(entries);

        assertThat(table.size()).isEqualTo(500);
        assertThat(entries).allSatisfy(entry -> assertThat(table.contains(entry)).isTrue());
        assertThat(IntStream.range(500, 1_500).mapToObj(i -> "entry-password-" + i))
                .noneSatisfy(other -> assertThat(table.contains(other)).isTrue());
        assertThat(table.contains(null)).isFalse();
    }

    @Test
    void emptyListAcceptsEverything() {
        CommonPasswords table = CommonPasswords.of(List.of());
        assertThat(table.size()).isZero();
        assertThat(table.contains("qwerty123456")).isFalse();
    }

    @Test
    void hashIsCaseInsensitiveAndNeverTheEmptyMarker() {
        assertThat(CommonPasswords.hash("Qwerty123456")).isEqualTo(CommonPasswords.hash("qwerty123456"))
                .isNotZero();
        assertThat(CommonPasswords.hash("")).isNotZero();
    }

    @Test
    void validatorDelegatesToTheList() {
        NotCommonPasswordValidator validator = new NotCommonPasswordValidator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("qwerty123456", null)).isFalse();
        assertThat(validator.isValid("correct-horse-battery", null)).isTrue();
    }
}
