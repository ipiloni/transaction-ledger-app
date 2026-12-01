package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.AuthResponse;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/** HTTP contract and OpenAPI docs of the public authentication endpoints; see {@link AuthController}. */
@Tag(name = "Authentication", description = "Account registration, login and logout (public)")
@RequestMapping(path = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
public interface AuthApi {

    @Operation(summary = "Register a new account",
            description = "Email is trimmed and lower-cased and must be unique. Password: 12-72 characters "
                    + "(at most 72 bytes in UTF-8, the BCrypt limit), not one of the most common passwords and not "
                    + "containing the email. Passwords are stored as BCrypt hashes only.")
    @ApiResponse(responseCode = "201", description = "Account created")
    @ApiResponse(responseCode = "409", description = "Email already registered (EMAIL_ALREADY_REGISTERED)")
    @PostMapping(path = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse register(@Valid @RequestBody RegisterRequest request);

    @Operation(summary = "Log in",
            description = "Returns a signed HS256 access token for API clients (send it as 'Authorization: Bearer') "
                    + "and also sets it in an HttpOnly, Secure, SameSite=Strict session cookie for browsers, which "
                    + "never need to read it. Wrong email and wrong password produce the same response, so accounts "
                    + "cannot be enumerated. Rate limited per client IP.")
    @ApiResponse(responseCode = "200", description = "Authenticated",
            headers = @Header(name = "Set-Cookie", description = "__Host-ledger_session=<token>; HttpOnly; Secure; "
                    + "SameSite=Strict; Path=/"))
    @ApiResponse(responseCode = "401", description = "Invalid email or password (INVALID_CREDENTIALS)")
    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    AuthResponse login(@Valid @RequestBody LoginRequest request, @Parameter(hidden = true) HttpServletResponse response);

    @Operation(summary = "Log out",
            description = "Deletes the session cookie. Tokens are stateless JWTs, so a token copied elsewhere stays "
                    + "valid until it expires.")
    @ApiResponse(responseCode = "204", description = "Session cookie cleared")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Parameter(hidden = true) HttpServletResponse response);
}
