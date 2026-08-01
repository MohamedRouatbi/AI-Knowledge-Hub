package com.aihub.auth.web.dto;

import com.aihub.auth.domain.Role;
import com.aihub.auth.domain.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/** Request and response payloads for the auth API. */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * Registers a brand-new organisation together with its first user, who
     * becomes the {@link Role#OWNER}. Joining an existing tenant by invitation
     * is a separate flow, added in a later phase.
     */
    public record RegisterRequest(
            @NotBlank @Size(max = 200) String organizationName,

            @NotBlank
            @Size(min = 3, max = 64)
            @Pattern(regexp = "^[a-z0-9][a-z0-9-]*[a-z0-9]$",
                    message = "must be lowercase letters, digits and hyphens")
            String organizationSlug,

            @NotBlank @Email @Size(max = 320) String email,

            // 12 is a deliberate floor: these accounts gate a company's entire
            // document corpus.
            @NotBlank @Size(min = 12, max = 200) String password,

            @NotBlank @Size(max = 200) String displayName) {
    }

    public record LoginRequest(
            @NotBlank String organizationSlug,
            @NotBlank @Email String email,
            @NotBlank String password) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record TokenResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresInSeconds) {

        public static TokenResponse bearer(String accessToken, String refreshToken, long expiresInSeconds) {
            return new TokenResponse(accessToken, refreshToken, "Bearer", expiresInSeconds);
        }
    }

    public record UserResponse(
            UUID id,
            UUID tenantId,
            String email,
            String displayName,
            Set<Role> roles) {

        public static UserResponse from(User user) {
            return new UserResponse(
                    user.getId(), user.getTenantId(), user.getEmail(),
                    user.getDisplayName(), user.getRoles());
        }
    }
}
