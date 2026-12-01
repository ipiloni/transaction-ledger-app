package com.ipiloni.transactionledgerapp.dto;

import com.ipiloni.transactionledgerapp.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/** Public view of a user. Never includes the password hash. */
@Schema(description = "Authenticated user profile")
public record UserResponse(
        @Schema(example = "8d2f6c1a-1b3e-4f5a-9c7d-0e1f2a3b4c5d") UUID id,
        @Schema(example = "Jane Doe") String fullName,
        @Schema(example = "jane.doe@example.com") String email,
        @Schema(example = "2026-12-01T09:00:00Z") Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getCreatedAt());
    }
}
