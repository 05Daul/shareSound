package com.sharesound.auth;

import com.sharesound.user.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record SocialLoginRequest(@NotBlank String provider, @NotBlank String token) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record DevLoginRequest(@NotBlank @Size(max = 50) String name) {}

    public record UserResponse(Long id, String name, String avatarKey) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getName(), user.getAvatarKey());
        }
    }

    public record AuthResponse(String accessToken, String refreshToken, UserResponse user) {}
}
