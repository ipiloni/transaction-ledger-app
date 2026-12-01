package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.config.OpenApiConfig;
import com.ipiloni.transactionledgerapp.dto.ChangePasswordRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/** HTTP contract and OpenAPI docs of the user endpoints; see {@link UserController}. */
@Tag(name = "Users", description = "Authenticated user profile and password")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RequestMapping(path = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
public interface UserApi {

    String CHANGE_PASSWORD_PATH = "/api/v1/users/me/password";

    @Operation(summary = "Get the authenticated user's profile")
    @GetMapping("/me")
    UserResponse me(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt);

    @Operation(summary = "Change the authenticated user's password",
            description = "Requires the current password. The new one follows the registration rules, must not be "
                    + "a common password or contain the email, and must differ from the current one. Tokens issued "
                    + "before the change remain valid until they expire. Rate limited per client IP like login.")
    @ApiResponse(responseCode = "204", description = "Password changed")
    @ApiResponse(responseCode = "400",
            description = "Current password incorrect (CURRENT_PASSWORD_INCORRECT) or invalid new password "
                    + "(VALIDATION_FAILED)")
    @PutMapping(path = "/me/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
                        @Valid @RequestBody ChangePasswordRequest request);
}
