package org.pranagrid.allocation.security;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record LoginResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds,
            UUID userId,
            String email,
            String fullName,
            Role role,
            UUID hospitalId
    ) {}

    public record RegisterUserRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotNull Role role,
            UUID hospitalId
    ) {}

    public record UserResponse(
            UUID id,
            String email,
            String fullName,
            Role role,
            UUID hospitalId,
            boolean active
    ) {}
}
