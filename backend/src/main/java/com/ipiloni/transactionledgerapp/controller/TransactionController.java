package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.PageResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionResponse;
import com.ipiloni.transactionledgerapp.dto.TransactionSort;
import com.ipiloni.transactionledgerapp.dto.TransactionSummaryResponse;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.security.JwtService;
import com.ipiloni.transactionledgerapp.service.TransactionService;
import com.ipiloni.transactionledgerapp.web.TransactionCsv;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/** Behavior of the transaction endpoints; the HTTP contract and its docs live in {@link TransactionApi}. */
@RestController
public class TransactionController implements TransactionApi {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @Override
    public ResponseEntity<TransactionResponse> create(Jwt jwt, String idempotencyKey, CreateTransactionRequest request) {
        TransactionService.CreationResult result =
                transactionService.create(JwtService.ownerId(jwt), idempotencyKey, request);
        if (result.replayed()) {
            return ResponseEntity.ok().header(IDEMPOTENT_REPLAYED_HEADER, "true").body(result.transaction());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(ServletUriComponentsBuilder.fromCurrentRequest()
                        .path("/{id}").buildAndExpand(result.transaction().id()).toUri())
                .body(result.transaction());
    }

    @Override
    public PageResponse<TransactionResponse> list(Jwt jwt, int page, int size, Instant from, Instant to,
                                                  TransactionDirection direction, TransactionSort sort) {
        return transactionService.list(JwtService.ownerId(jwt), from, to, direction, page, size, sort);
    }

    @Override
    public ResponseEntity<byte[]> export(Jwt jwt, Instant from, Instant to, TransactionDirection direction,
                                         TransactionSort sort) {
        byte[] csv = TransactionCsv.write(transactionService.export(JwtService.ownerId(jwt), from, to, direction, sort));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("ledger-transactions.csv").build().toString())
                .body(csv);
    }

    @Override
    public TransactionSummaryResponse summary(Jwt jwt, Instant from, Instant to) {
        return transactionService.summary(JwtService.ownerId(jwt), from, to);
    }

    @Override
    public TransactionResponse get(Jwt jwt, UUID id) {
        return transactionService.get(JwtService.ownerId(jwt), id);
    }
}
