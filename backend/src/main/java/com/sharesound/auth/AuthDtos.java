package com.sharesound.auth;

import com.sharesound.user.UserDtos.UserResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record SocialLoginRequest(@NotBlank String provider, @NotBlank String token) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record DevLoginRequest(@NotBlank @Size(max = 50) String name) {}

    public record AuthResponse(@NotNull String accessToken, @NotNull String refreshToken, @NotNull UserResponse user) {}
}
