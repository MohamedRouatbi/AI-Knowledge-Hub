package com.aihub.auth.web;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The JWKS endpoint is public. Publishing private key material here would let
 * anyone mint valid tokens for any tenant, so this is worth its own test rather
 * than trusting that {@code toPublicJWK()} was remembered.
 */
class JwksControllerTest {

    private static RSAKey signingKey;

    @BeforeAll
    static void generateKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        signingKey = new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                .privateKey((RSAPrivateKey) pair.getPrivate())
                .keyID("test-key")
                .build();
    }

    @Test
    @DisplayName("the published JWK set contains no private key material")
    @SuppressWarnings("unchecked")
    void neverPublishesPrivateKeyMaterial() {
        Map<String, Object> jwks = new JwksController(signingKey).jwks();

        var keys = (java.util.List<Map<String, Object>>) jwks.get("keys");
        assertThat(keys).hasSize(1);

        // RFC 7518: "d", "p", "q", "dp", "dq", "qi" are the RSA private fields.
        assertThat(keys.get(0))
                .as("private RSA parameters must never be serialised")
                .doesNotContainKeys("d", "p", "q", "dp", "dq", "qi");
    }

    @Test
    @DisplayName("the published JWK set contains what a verifier needs")
    @SuppressWarnings("unchecked")
    void publishesVerificationMaterial() {
        Map<String, Object> jwks = new JwksController(signingKey).jwks();
        var key = ((java.util.List<Map<String, Object>>) jwks.get("keys")).get(0);

        assertThat(key).containsKeys("kty", "n", "e", "kid");
        assertThat(key.get("kty")).isEqualTo("RSA");
        assertThat(key.get("kid")).isEqualTo("test-key");
    }

    @Test
    @DisplayName("the private key is still usable for signing - we only stripped the published copy")
    void signingKeyItselfRetainsPrivateMaterial() {
        assertThat(signingKey.isPrivate()).isTrue();
    }
}
