package com.ipiloni.transactionledgerapp.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Signed access token")
public record AuthResponse(
        @Schema(description = "JWT to send as 'Authorization: Bearer <token>'") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(description = "Seconds until the token expires", example = "3600") long expiresIn) {

    public static AuthResponse bearer(String token, long expiresInSeconds) {
        return new AuthResponse(token, "Bearer", expiresInSeconds);
    }
}
