package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.config.OpenApiConfig;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** HTTP contract and OpenAPI docs of the user endpoints; see {@link UserController}. */
@Tag(name = "Users", description = "Authenticated user profile")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RequestMapping(path = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
public interface UserApi {

    @Operation(summary = "Get the authenticated user's profile")
    @GetMapping("/me")
    UserResponse me(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt);
}
