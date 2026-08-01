package com.aihub.auth.service;

import com.aihub.auth.domain.RefreshToken;
import com.aihub.auth.domain.Role;
import com.aihub.auth.domain.Tenant;
import com.aihub.auth.domain.User;
import com.aihub.auth.repository.RefreshTokenRepository;
import com.aihub.auth.repository.TenantRepository;
import com.aihub.auth.repository.UserRepository;
import com.aihub.auth.web.dto.AuthDtos.LoginRequest;
import com.aihub.auth.web.dto.AuthDtos.RegisterRequest;
import com.aihub.auth.web.dto.AuthDtos.TokenResponse;
import com.aihub.shared.error.ApiException;
import com.aihub.shared.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final TenantRepository tenants;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AuthService(TenantRepository tenants,
                       UserRepository users,
                       RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder,
                       TokenService tokenService) {
        this.tenants = tenants;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    /** Creates an organisation and its first user, who becomes the OWNER. */
    @Transactional
    public TokenResponse register(RegisterRequest request) {
        if (tenants.existsBySlug(request.organizationSlug())) {
            throw ApiException.conflict(
                    "That organization identifier is already taken",
                    Map.of("organizationSlug", request.organizationSlug()));
        }

        Tenant tenant = tenants.save(new Tenant(request.organizationSlug(), request.organizationName()));

        User owner = users.save(new User(
                tenant.getId(),
                normalizeEmail(request.email()),
                passwordEncoder.encode(request.password()),
                request.displayName(),
                EnumSet.of(Role.OWNER)));

        log.info("Registered tenant {} with owner {}", tenant.getSlug(), owner.getId());
        return issueTokens(owner);
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        Tenant tenant = tenants.findBySlug(request.organizationSlug()).orElse(null);
        User user = tenant == null
                ? null
                : users.findByTenantIdAndEmailIgnoreCase(tenant.getId(), normalizeEmail(request.email()))
                        .orElse(null);

        // One generic failure for "no such tenant", "no such user" and "wrong
        // password". Distinguishing them would let an attacker enumerate which
        // organisations and addresses exist.
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            // Still hash something on the miss path so a non-existent account
            // does not answer measurably faster than a wrong password.
            if (user == null) {
                passwordEncoder.encode(request.password());
            }
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Invalid organization, email or password");
        }

        if (!user.isActive() || tenant.getStatus() != Tenant.TenantStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "This account is not active");
        }

        return issueTokens(user);
    }

    /**
     * Exchanges a refresh token for a new pair, rotating the old one.
     *
     * <p>Rotation means a stolen token is usable at most once, and a replay of
     * an already-rotated token is a detectable signal — handled below.
     */
    @Transactional
    public TokenResponse refresh(String rawRefreshToken) {
        RefreshToken stored = tokenService.findByRawToken(rawRefreshToken);
        if (stored == null) {
            throw new ApiException(ErrorCode.TOKEN_EXPIRED, "Refresh token is not valid");
        }

        if (stored.getRevokedAt() != null) {
            // A token that was already rotated is being presented again: either
            // it was stolen, or a client is replaying. Either way, end every
            // session for this user rather than guess which holder is genuine.
            int revoked = tokenService.revokeAllFor(stored.getUserId());
            log.warn("Replayed refresh token for user {} - revoked {} active token(s)",
                    stored.getUserId(), revoked);
            throw new ApiException(ErrorCode.TOKEN_EXPIRED, "Refresh token is not valid");
        }

        if (!stored.isUsable(Instant.now())) {
            throw new ApiException(ErrorCode.TOKEN_EXPIRED, "Refresh token has expired");
        }

        User user = users.findById(stored.getUserId())
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
        if (!user.isActive()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "This account is not active");
        }

        tokenService.revoke(stored);
        return issueTokens(user);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        RefreshToken stored = tokenService.findByRawToken(rawRefreshToken);
        // Logout is idempotent: an unknown or already-revoked token still
        // reports success, so a client can always reach a logged-out state.
        if (stored != null && stored.getRevokedAt() == null) {
            tokenService.revoke(stored);
        }
    }

    @Transactional(readOnly = true)
    public User requireUser(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User", userId));
    }

    private TokenResponse issueTokens(User user) {
        return TokenResponse.bearer(
                tokenService.issueAccessToken(user),
                tokenService.issueRefreshToken(user),
                tokenService.accessTokenTtlSeconds());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }
}
