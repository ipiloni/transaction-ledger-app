package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.CreateRecipientRequest;
import com.ipiloni.transactionledgerapp.dto.RecipientResponse;
import com.ipiloni.transactionledgerapp.security.JwtService;
import com.ipiloni.transactionledgerapp.service.RecipientService;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Behavior of the recipient endpoints; the HTTP contract and its docs live in {@link RecipientApi}. */
@RestController
public class RecipientController implements RecipientApi {

    private final RecipientService recipientService;

    public RecipientController(RecipientService recipientService) {
        this.recipientService = recipientService;
    }

    @Override
    public List<RecipientResponse> list(Jwt jwt) {
        return recipientService.list(JwtService.ownerId(jwt));
    }

    @Override
    public RecipientResponse create(Jwt jwt, CreateRecipientRequest request) {
        return recipientService.create(JwtService.ownerId(jwt), request);
    }

    @Override
    public void delete(Jwt jwt, UUID id) {
        recipientService.delete(JwtService.ownerId(jwt), id);
    }
}
