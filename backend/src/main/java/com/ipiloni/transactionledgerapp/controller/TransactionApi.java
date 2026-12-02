package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.config.OpenApiConfig;
import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.PageResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.dto.TransactionSummaryResponse;
import com.ipiloni.transactionledgerapp.dto.ValidationPatterns;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

/**
 * HTTP contract of the transaction endpoints: routes, parameters, validation and OpenAPI docs.
 * {@link TransactionController} only holds the behavior. The owner is always taken from the
 * validated JWT; no endpoint accepts a user id.
 */
@Tag(name = "Transactions", description = "Record and review the authenticated user's transactions")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RequestMapping(path = "/api/v1/transactions", produces = MediaType.APPLICATION_JSON_VALUE)
public interface TransactionApi {

    String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    String IDEMPOTENT_REPLAYED_HEADER = "Idempotent-Replayed";
    int MAX_PAGE_SIZE = 100;
    /** Bounds the OFFSET (at most 100,000 skipped rows); keyset pagination is the step beyond. */
    int MAX_PAGE = 1_000;
    String CSV = "text/csv";

    String SORT_DESCRIPTION = "Sort field and direction. `amount` orders by the signed amount (received positive, "
            + "sent negative) within each currency, currencies alphabetically, since amounts in different "
            + "currencies are not comparable without an exchange rate. Ties are broken newest first.";

    @Operation(summary = "Record a transaction",
            description = """
                    Records a transaction owned by the authenticated user; the owner can never be set by the \
                    client (unknown fields such as `userId` are rejected).

                    **Idempotency:** send an `Idempotency-Key` header (e.g. a UUID) to make retries safe. \
                    Retrying with the same key and payload returns the original transaction with \
                    `200` and `Idempotent-Replayed: true`; the same key with a different payload returns \
                    `422 IDEMPOTENCY_KEY_REUSED`. Keys are scoped per user.""")
    @ApiResponse(responseCode = "201", description = "Transaction recorded",
            headers = @Header(name = "Location", description = "URL of the new transaction"))
    @ApiResponse(responseCode = "200", description = "Idempotent replay of a previously recorded transaction",
            headers = @Header(name = IDEMPOTENT_REPLAYED_HEADER, description = "Always 'true'"))
    @ApiResponse(responseCode = "415", description = "Content-Type is not application/json (UNSUPPORTED_MEDIA_TYPE)")
    @ApiResponse(responseCode = "422",
            description = "Idempotency key reused with a different payload (IDEMPOTENCY_KEY_REUSED)")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TransactionResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(in = ParameterIn.HEADER, description = "Optional client-generated key, 8-64 chars [A-Za-z0-9_-]",
                    example = "6f1d7c2e-3b4a-4f5e-8d9c-0a1b2c3d4e5f")
            @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false)
            @Pattern(regexp = ValidationPatterns.IDEMPOTENCY_KEY,
                    message = "must be 8-64 characters: letters, digits, '-' or '_'")
            String idempotencyKey,
            @Valid @RequestBody CreateTransactionRequest request);

    @Operation(summary = "List transaction history",
            description = """
                    Returns one page of the authenticated user's transactions, most recent first by default. \
                    Ordering always ends with the transaction id so pages are stable when timestamps are equal.

                    **Date filter:** `from` and `to` are ISO-8601 instants (`2026-01-01T00:00:00Z`; offsets such \
                    as `+02:00` are converted to UTC). Both bounds are **inclusive** and each is optional. \
                    `from` after `to` returns `400 INVALID_DATE_RANGE`. A page beyond the last one returns an \
                    empty `content`.

                    **Depth:** `page` goes up to 1,000. Deeper offsets make the database walk every skipped \
                    row; narrow the dates or reverse the sort to reach older or smaller entries.""")
    @ApiResponse(responseCode = "200", description = "Page of transactions (possibly empty)")
    @GetMapping
    PageResponse<TransactionResponse> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Zero-based page number, 0 to 1,000",
                    schema = @Schema(minimum = "0", maximum = "1000", defaultValue = "0"))
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @Parameter(description = "Page size, 1 to 100",
                    schema = @Schema(minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
            @Parameter(description = "Inclusive lower bound (ISO-8601 instant)", example = "2026-01-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Inclusive upper bound (ISO-8601 instant)", example = "2026-01-31T23:59:59Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @Parameter(description = "Only received (CREDIT) or only sent (DEBIT) transactions; both when omitted")
            @RequestParam(required = false) TransactionDirection direction,
            @Parameter(description = SORT_DESCRIPTION, schema = @Schema(type = "string",
                    allowableValues = {"createdAt,desc", "createdAt,asc", "amount,desc", "amount,asc"},
                    defaultValue = TransactionSort.DEFAULT))
            @RequestParam(defaultValue = TransactionSort.DEFAULT) TransactionSort sort);

    @Operation(summary = "Export the history as CSV",
            description = """
                    Every transaction matching the same filters as the history (`from`, `to`, `direction`, \
                    `sort`), all pages at once, as a CSV file: UTF-8 with a byte order mark, comma separated, \
                    CRLF line ends and a header row \
                    (`date,direction,amount,signed_amount,currency,description,counterparty_iban,counterparty_name,id`). \
                    Amounts keep the currency's decimals with a dot; dates are UTC instants. Free-text cells \
                    that a spreadsheet would run as a formula start with an apostrophe.

                    At most 10,000 rows: a larger result returns `422 EXPORT_TOO_LARGE` and no file, never a \
                    truncated one. Errors are JSON, as everywhere else.""")
    @ApiResponse(responseCode = "200", description = "The CSV file",
            headers = @Header(name = "Content-Disposition", description = "attachment; filename=\"ledger-transactions.csv\""),
            content = @Content(mediaType = TransactionApi.CSV, schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "422", description = "More than 10,000 transactions match (EXPORT_TOO_LARGE)")
    @GetMapping(path = "/export", produces = CSV)
    void export(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Inclusive lower bound (ISO-8601 instant)", example = "2026-01-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Inclusive upper bound (ISO-8601 instant)", example = "2026-12-31T23:59:59Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @Parameter(description = "Only received (CREDIT) or only sent (DEBIT) transactions; both when omitted")
            @RequestParam(required = false) TransactionDirection direction,
            @Parameter(description = SORT_DESCRIPTION, schema = @Schema(type = "string",
                    allowableValues = {"createdAt,desc", "createdAt,asc", "amount,desc", "amount,asc"},
                    defaultValue = TransactionSort.DEFAULT))
            @RequestParam(defaultValue = TransactionSort.DEFAULT) TransactionSort sort,
            HttpServletResponse response) throws IOException;

    @Operation(summary = "Totals received and sent",
            description = """
                    Sums the authenticated user's CREDIT (received) and DEBIT (sent) amounts per currency, \
                    in the same optional, inclusive date range as the history. Amounts in different \
                    currencies are never added together. Currencies come largest volume first.""")
    @ApiResponse(responseCode = "200", description = "Totals per currency (empty when nothing moved)")
    @GetMapping("/summary")
    TransactionSummaryResponse summary(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Inclusive lower bound (ISO-8601 instant)", example = "2026-12-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Inclusive upper bound (ISO-8601 instant)", example = "2026-12-31T23:59:59Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to);

    @Operation(summary = "Get one transaction",
            description = "Returns 404 both when the id does not exist and when it belongs to another user, "
                    + "so transaction ids cannot be probed.")
    @ApiResponse(responseCode = "200", description = "The transaction")
    @ApiResponse(responseCode = "404", description = "Not found or not owned by the caller (TRANSACTION_NOT_FOUND)")
    @GetMapping("/{id}")
    TransactionResponse get(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
                            @Parameter(description = "Transaction id") @PathVariable UUID id);
}
