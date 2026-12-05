package com.cloudops.platform.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 3, max = 50)
            @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "Username may only contain letters, digits, dots, underscores, or hyphens")
            String username,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotBlank @Size(min = 2, max = 150) String fullName
    ) {}

    public record LoginRequest(
            @NotBlank String identifier,
            @NotBlank String password
    ) {}

    public record RefreshRequest(
            @NotBlank String refreshToken
    ) {}

    public record LogoutRequest(
            String refreshToken
    ) {}

    public record UpdateProfileRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName
    ) {}

    public record UpdateUserRolesRequest(
            Set<String> roles
    ) {}

    public record UpdateUserStatusRequest(
            boolean active
    ) {}

    public record UserProfileResponse(
            UUID id,
            String email,
            String username,
            String fullName,
            boolean active,
            Set<String> roles,
            Instant lastLoginAt,
            Instant createdAt
    ) {}

    public record AuthResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresInSeconds,
            UserProfileResponse user
    ) {}
}
