package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.config.OpenApiConfig;
import com.ipiloni.transactionledgerapp.dto.CurrencyResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

/** HTTP contract of the reference data endpoints; see {@link CurrencyController}. */
@Tag(name = "Reference data", description = "Values clients need to build valid requests")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RequestMapping(path = "/api/v1/currencies", produces = MediaType.APPLICATION_JSON_VALUE)
public interface CurrencyApi {

    @Operation(summary = "List supported currencies",
            description = "The currencies a transaction may use, with the decimal places each one allows. Clients "
                    + "should use this list instead of hard-coding one, so both sides always agree.")
    @GetMapping
    List<CurrencyResponse> list();
}
