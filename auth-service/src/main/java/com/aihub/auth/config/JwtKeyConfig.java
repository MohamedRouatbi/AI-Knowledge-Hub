package com.aihub.auth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.UUID;

/**
 * Supplies the RSA keypair used to sign access tokens, and publishes the public
 * half as a JWK set.
 *
 * <p>Asymmetric signing (RS256) rather than a shared HMAC secret: the gateway
 * and every other service need only the <em>public</em> key, fetched from the
 * JWKS endpoint. No signing secret is ever distributed across the fleet, so a
 * compromised downstream service cannot mint tokens.
 */
@Configuration
public class JwtKeyConfig {

    private static final Logger log = LoggerFactory.getLogger(JwtKeyConfig.class);

    @Bean
    public RSAKey rsaKey(JwtProperties properties) {
        if (properties.hasConfiguredKeyPair()) {
            return fromConfiguredPem(properties);
        }
        return generateEphemeral();
    }

    private RSAKey fromConfiguredPem(JwtProperties properties) {
        RSAPrivateKey privateKey = RsaKeyConverters.pkcs8()
                .convert(new ByteArrayInputStream(properties.getPrivateKeyPem().getBytes(StandardCharsets.UTF_8)));
        RSAPublicKey publicKey = RsaKeyConverters.x509()
                .convert(new ByteArrayInputStream(properties.getPublicKeyPem().getBytes(StandardCharsets.UTF_8)));

        log.info("JWT signing key loaded from configuration");
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(UUID.nameUUIDFromBytes(publicKey.getEncoded()).toString())
                .build();
    }

    private RSAKey generateEphemeral() {
        // Deliberately loud: an ephemeral key means every restart invalidates
        // all outstanding access tokens, and two instances would sign with
        // different keys. Fine for a laptop, wrong anywhere else.
        log.warn("""
                No JWT keypair configured - generating an EPHEMERAL RSA key.
                Access tokens will be invalidated on every restart and multiple
                instances will not share a key. Set JWT_PRIVATE_KEY_PEM and
                JWT_PUBLIC_KEY_PEM outside local development.""");
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                    .privateKey((RSAPrivateKey) pair.getPrivate())
                    .keyID(UUID.randomUUID().toString())
                    .build();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to generate an RSA keypair for JWT signing", ex);
        }
    }

    @Bean
    public JWKSource<SecurityContext> jwkSource(RSAKey rsaKey) {
        return new ImmutableJWKSet<>(new JWKSet(rsaKey));
    }

    @Bean
    public JwtEncoder jwtEncoder(JWKSource<SecurityContext> jwkSource) {
        return new NimbusJwtEncoder(jwkSource);
    }

    /** Lets auth-service validate its own tokens (e.g. for {@code /me}). */
    @Bean
    public JwtDecoder jwtDecoder(RSAKey rsaKey) throws Exception {
        return NimbusJwtDecoder.withPublicKey(rsaKey.toRSAPublicKey()).build();
    }
}
