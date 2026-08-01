package com.aihub.auth.web;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Publishes the public half of the signing key as a JWK set.
 *
 * <p>The gateway and every other service point their {@code jwk-set-uri} here.
 * Rotating the signing key then requires no redeploy of anything downstream.
 */
@RestController
public class JwksController {

    private final JWKSet publicJwkSet;

    public JwksController(RSAKey rsaKey) {
        // toPublicJWK() strips the private key material. Getting this wrong
        // would publish the signing key to anyone who asks.
        this.publicJwkSet = new JWKSet(rsaKey.toPublicJWK());
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return publicJwkSet.toJSONObject();
    }
}
