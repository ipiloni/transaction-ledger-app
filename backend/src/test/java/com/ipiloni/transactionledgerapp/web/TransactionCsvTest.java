package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.dto.TransactionResponse;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionCsvTest {

    private static final UUID ID = UUID.fromString("3f1c2b0e-8a4d-4c1e-9b7a-2d5e6f708192");
    private static final Instant AT = Instant.parse("2026-12-01T09:00:00.123456Z");

    private static TransactionResponse row(TransactionDirection direction, String amount, String currency,
                                           String description, String name) {
        return new TransactionResponse(ID, direction, new BigDecimal(amount), currency, description,
                "DE89370400440532013000", name, AT);
    }

    private static byte[] bytes(TransactionResponse... rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            TransactionCsv.write(List.of(rows), out);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return out.toByteArray();
    }

    private static String csv(TransactionResponse... rows) {
        return new String(bytes(rows), StandardCharsets.UTF_8);
    }

    @Test
    void startsWithABomAndAHeaderAndEndsEveryLineWithCrlf() {
        byte[] bytes = bytes();
        assertThat(bytes).startsWith(0xEF, 0xBB, 0xBF);
        assertThat(new String(bytes, StandardCharsets.UTF_8)).isEqualTo("﻿" + TransactionCsv.HEADER + "\r\n");
    }

    @Test
    void writesExactAmountsWithASignedColumnAndUtcDates() {
        String text = csv(row(TransactionDirection.DEBIT, "1250.50", "EUR", "Flat rent", "Northside Lettings"),
                row(TransactionDirection.CREDIT, "9800", "JPY", "Refund", null),
                row(TransactionDirection.CREDIT, "999999999999999.99", "EUR", "Big", null));

        assertThat(text.split("\r\n")).containsExactly(
                "﻿" + TransactionCsv.HEADER,
                "2026-12-01T09:00:00.123456Z,DEBIT,1250.50,-1250.50,EUR,Flat rent,DE89370400440532013000,Northside Lettings," + ID,
                "2026-12-01T09:00:00.123456Z,CREDIT,9800,9800,JPY,Refund,DE89370400440532013000,," + ID,
                "2026-12-01T09:00:00.123456Z,CREDIT,999999999999999.99,999999999999999.99,EUR,Big,DE89370400440532013000,," + ID);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "Rent, December|`\"Rent, December\"`",
        "The \"blue\" flat|`\"The \"\"blue\"\" flat\"`",
        "Café Lumière ☕ m²|Café Lumière ☕ m²",
        "plain|plain",
    })
    void quotesOnlyWhatRfc4180Requires(String value, String expected) {
        assertThat(TransactionCsv.text(value)).isEqualTo(expected);
    }

    @Test
    void quotesLineBreaks() {
        assertThat(TransactionCsv.text("two\nlines")).isEqualTo("\"two\nlines\"");
        assertThat(TransactionCsv.text("two\r\nlines")).isEqualTo("\"two\r\nlines\"");
    }

    /** CWE-1236: a cell that starts like a formula is shown as text, never run by the spreadsheet. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"=HYPERLINK(\"http://evil.example\",\"Click\")", "+1+1", "-2+3", "@SUM(A1:A9)",
        "\t=1+1", "\r=1+1", "=cmd|' /C calc'!A0"})
    void neutralizesFormulaLikeText(String value) {
        String cell = TransactionCsv.text(value);
        String unquoted = cell.startsWith("\"") ? cell.substring(1, cell.length() - 1).replace("\"\"", "\"") : cell;
        assertThat(unquoted).isEqualTo("'" + value);
    }

    @Test
    void neutralizesTheNameAndTheDescriptionButNeverItsOwnNumbers() {
        String line = csv(row(TransactionDirection.DEBIT, "10.00", "EUR", "=1+1", "@payee")).split("\r\n")[1];
        assertThat(line).contains(",-10.00,EUR,'=1+1,DE89370400440532013000,'@payee,");
    }

    @Test
    void emptyAndMissingTextAreEmptyCells() {
        assertThat(TransactionCsv.text(null)).isEmpty();
        assertThat(TransactionCsv.text("")).isEmpty();
    }
}
