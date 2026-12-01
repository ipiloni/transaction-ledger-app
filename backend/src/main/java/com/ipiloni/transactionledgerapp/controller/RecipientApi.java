package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.config.OpenApiConfig;
import com.ipiloni.transactionledgerapp.dto.CreateRecipientRequest;
import com.ipiloni.transactionledgerapp.dto.RecipientResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;
import java.util.UUID;

/** HTTP contract of the saved payees; see {@link RecipientController}. */
@Tag(name = "Recipients", description = "Counterparties saved by the authenticated user to record transactions faster")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RequestMapping(path = "/api/v1/recipients", produces = MediaType.APPLICATION_JSON_VALUE)
public interface RecipientApi {

    @Operation(summary = "List saved recipients", description = "Sorted by name. At most 100 per user.")
    @GetMapping
    List<RecipientResponse> list(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt);

    @Operation(summary = "Save a recipient")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "409", description = "That IBAN is already saved (RECIPIENT_ALREADY_SAVED)")
    @ApiResponse(responseCode = "422", description = "100 recipients already saved (RECIPIENT_LIMIT_REACHED)")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    RecipientResponse create(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
                             @Valid @RequestBody CreateRecipientRequest request);

    @Operation(summary = "Delete a saved recipient",
            description = "Returns 404 both when the id does not exist and when it belongs to another user.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found or not owned by the caller (RECIPIENT_NOT_FOUND)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
                @Parameter(description = "Recipient id") @PathVariable UUID id);
}
