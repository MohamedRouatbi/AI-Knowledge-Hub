package com.aihub.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "aihub.jwt")
public class JwtProperties {

    /** {@code iss} claim. The gateway checks this on every request. */
    private String issuer = "https://auth.ai-knowledge-hub.local";

    /** Short by design: revocation is handled by refusing to refresh. */
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    private Duration refreshTokenTtl = Duration.ofDays(7);

    /** RSA private key, PKCS#8 PEM. Blank in dev triggers an ephemeral keypair. */
    private String privateKeyPem = "";

    /** RSA public key, X.509 PEM. Must pair with {@link #privateKeyPem}. */
    private String publicKeyPem = "";

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        this.accessTokenTtl = accessTokenTtl;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public String getPrivateKeyPem() {
        return privateKeyPem;
    }

    public void setPrivateKeyPem(String privateKeyPem) {
        this.privateKeyPem = privateKeyPem;
    }

    public String getPublicKeyPem() {
        return publicKeyPem;
    }

    public void setPublicKeyPem(String publicKeyPem) {
        this.publicKeyPem = publicKeyPem;
    }

    public boolean hasConfiguredKeyPair() {
        return !privateKeyPem.isBlank() && !publicKeyPem.isBlank();
    }
}
