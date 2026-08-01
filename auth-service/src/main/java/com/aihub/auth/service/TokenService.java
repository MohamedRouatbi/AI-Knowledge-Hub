package com.aihub.auth.service;

import com.aihub.auth.config.JwtProperties;
import com.aihub.auth.domain.RefreshToken;
import com.aihub.auth.domain.Role;
import com.aihub.auth.domain.User;
import com.aihub.auth.repository.RefreshTokenRepository;
import com.aihub.shared.security.HubHeaders;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Mints access tokens (signed JWTs) and refresh tokens (opaque random strings).
 *
 * <p>The two are deliberately different kinds of credential. The access token is
 * self-describing so the gateway can validate it without a database round trip.
 * The refresh token carries no claims at all — it is a random value whose only
 * meaning comes from a database row, which is what makes it revocable.
 */
@Service
public class TokenService {

    private static final String TOKEN_TYPE_ACCESS = "access";
    private static final int REFRESH_TOKEN_BYTES = 32;

    private final JwtEncoder jwtEncoder;
    private final JwtProperties properties;
    private final RefreshTokenRepository refreshTokens;
    private final SecureRandom random = new SecureRandom();

    public TokenService(JwtEncoder jwtEncoder,
                        JwtProperties properties,
                        RefreshTokenRepository refreshTokens) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.refreshTokens = refreshTokens;
    }

    public String issueAccessToken(User user) {
        Instant now = Instant.now();
        List<String> roles = user.getRoles().stream().map(Role::name).toList();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.getIssuer())
                .issuedAt(now)
                .expiresAt(now.plus(properties.getAccessTokenTtl()))
                .subject(user.getId().toString())
                .claim(HubHeaders.Claims.TENANT_ID, user.getTenantId().toString())
                .claim(HubHeaders.Claims.ROLES, roles)
                .claim(HubHeaders.Claims.TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .claim("email", user.getEmail())
                .claim("name", user.getDisplayName())
                .build();

        // RS256 with the key id, so the gateway can pick the right JWK.
        JwsHeader header = JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256)
                .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long accessTokenTtlSeconds() {
        return properties.getAccessTokenTtl().toSeconds();
    }

    /**
     * Creates a refresh token, persisting only its hash.
     *
     * @return the raw token — the single time it exists outside the client
     */
    public String issueRefreshToken(User user) {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        refreshTokens.save(new RefreshToken(
                user.getId(), hash(raw), Instant.now().plus(properties.getRefreshTokenTtl())));
        return raw;
    }

    /**
     * Looks a refresh token up by its hash.
     *
     * <p>Returns the row whatever its state — expired or revoked included —
     * because the caller must be able to tell "unknown token" apart from
     * "replayed token", which are handled differently.
     */
    public RefreshToken findByRawToken(String rawToken) {
        return refreshTokens.findByTokenHash(hash(rawToken)).orElse(null);
    }

    public void revoke(RefreshToken token) {
        token.revoke();
        refreshTokens.save(token);
    }

    /**
     * Revokes every token a user holds, in its own transaction.
     *
     * <p>Called on logout-everywhere, and on detecting a replayed refresh token
     * — a token presented after it was already rotated means either theft or a
     * broken client, and both warrant cutting the session off.
     *
     * <p>{@link Propagation#REQUIRES_NEW} is load-bearing, not decoration. The
     * replay path revokes and then throws to reject the request; if this joined
     * the caller's transaction, that exception would roll the revocation back
     * and the stolen token would remain valid. The security response has to
     * outlive the rejected request.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int revokeAllFor(java.util.UUID userId) {
        return refreshTokens.revokeAllForUser(userId, Instant.now());
    }

    static String hash(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
