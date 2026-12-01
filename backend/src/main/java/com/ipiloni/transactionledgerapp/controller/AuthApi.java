package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.AuthResponse;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/** HTTP contract and OpenAPI docs of the public authentication endpoints; see {@link AuthController}. */
@Tag(name = "Authentication", description = "Account registration and token issuance (public)")
@RequestMapping(path = "/api/v1/auth", consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.APPLICATION_JSON_VALUE)
public interface AuthApi {

    @Operation(summary = "Register a new account",
            description = "Email is trimmed and lower-cased and must be unique. Password: 12-72 characters "
                    + "(at most 72 bytes in UTF-8, the BCrypt limit). Passwords are stored as BCrypt hashes only.")
    @ApiResponse(responseCode = "201", description = "Account created")
    @ApiResponse(responseCode = "409", description = "Email already registered (EMAIL_ALREADY_REGISTERED)")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse register(@Valid @RequestBody RegisterRequest request);

    @Operation(summary = "Log in and obtain a JWT",
            description = "Returns a signed HS256 access token. Wrong email and wrong password produce the "
                    + "same response, so accounts cannot be enumerated. Rate limited per client IP.")
    @ApiResponse(responseCode = "200", description = "Authenticated")
    @ApiResponse(responseCode = "401", description = "Invalid email or password (INVALID_CREDENTIALS)")
    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody LoginRequest request);
}
