package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.dto.TransactionResponse;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Writes transactions as CSV (RFC 4180) for spreadsheets and accounting tools.
 *
 * <ul>
 *   <li>UTF-8 with a byte order mark, so Excel shows accents and symbols correctly; comma separated,
 *       CRLF line ends, a header row.</li>
 *   <li>Amounts keep the currency's exact decimals ("1250.50", "9800") with a dot, as text built from
 *       the BigDecimal, never through a double. {@code signed_amount} carries the direction as a sign so
 *       a column can simply be summed.</li>
 *   <li>Dates are ISO-8601 instants in UTC, the same as the API: unambiguous in every locale.</li>
 *   <li><b>Formula injection (CWE-1236):</b> a spreadsheet runs a cell that starts with {@code = + - @},
 *       a tab or a carriage return as a formula, and a description is free text a user typed. Such
 *       free-text cells get a leading apostrophe, which spreadsheets show as plain text (OWASP's
 *       recommendation). Values this class generates itself (amounts, dates, codes) are never
 *       touched, so a negative signed amount stays a number.</li>
 * </ul>
 */
public final class TransactionCsv {

    static final String HEADER = "date,direction,amount,signed_amount,currency,description,counterparty_iban,"
            + "counterparty_name,id";
    private static final String BOM = "﻿";
    private static final String CRLF = "\r\n";

    private TransactionCsv() {
    }

    /** Encodes straight into {@code out} (the response), so the file is never held as one String or byte[]. */
    public static void write(List<TransactionResponse> rows, OutputStream out) throws IOException {
        Writer csv = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        csv.append(BOM).append(HEADER).append(CRLF);
        for (TransactionResponse row : rows) {
            String amount = row.amount().toPlainString();
            csv.append(row.createdAt().toString()).append(',')
                    .append(row.direction().name()).append(',')
                    .append(amount).append(',')
                    .append(row.direction() == TransactionDirection.DEBIT ? "-" + amount : amount).append(',')
                    .append(row.currency()).append(',')
                    .append(text(row.description())).append(',')
                    .append(row.counterpartyIban()).append(',')
                    .append(text(row.counterpartyName())).append(',')
                    .append(row.id().toString()).append(CRLF);
        }
        csv.flush();
    }

    /** A free-text cell: neutralized if a spreadsheet would read it as a formula, quoted when needed. */
    static String text(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = startsLikeAFormula(value) ? "'" + value : value;
        boolean needsQuotes = safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\n') >= 0
                || safe.indexOf('\r') >= 0;
        return needsQuotes ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
    }

    private static boolean startsLikeAFormula(String value) {
        char first = value.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r';
    }
}
