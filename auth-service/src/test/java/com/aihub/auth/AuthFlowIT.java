package com.aihub.auth;

// Boot 4 moved to Jackson 3 (tools.jackson.*), so com.fasterxml ObjectMapper is
// no longer a bean. JsonPath keeps this test independent of that entirely.
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
// Boot 4 relocated this out of spring-boot-test-autoconfigure.
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end authentication flow against a real PostgreSQL, including the real
 * Flyway migration — which also verifies the migration matches the JPA mappings
 * (Hibernate runs with {@code ddl-auto: validate}).
 *
 * <p>{@code disabledWithoutDocker} means this skips on a machine with no Docker
 * running rather than failing the build; CI always has one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIT {

    // Testcontainers 2.x made the container classes non-generic; the old
    // PostgreSQLContainer<?> self-typing is gone.
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    private static int uniqueCounter = 0;

    private String uniqueSlug() {
        return "acme-" + (++uniqueCounter) + "-" + System.nanoTime() % 100000;
    }

    /** @return the raw JSON response body */
    private String register(String slug, String email, String password) throws Exception {
        String body = """
                {
                  "organizationName": "Acme Corporation",
                  "organizationSlug": "%s",
                  "email": "%s",
                  "password": "%s",
                  "displayName": "Ada Lovelace"
                }""".formatted(slug, email, password);

        return mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn().getResponse().getContentAsString();
    }

    private static String field(String json, String path) {
        return JsonPath.read(json, path);
    }

    @Test
    @DisplayName("register then call /me with the issued access token")
    void registerAndFetchProfile() throws Exception {
        String slug = uniqueSlug();
        String tokens = register(slug, "ada@acme.test", "correct-horse-battery");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + field(tokens, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@acme.test"))
                .andExpect(jsonPath("$.displayName").value("Ada Lovelace"))
                // The first user of a new organisation owns it.
                .andExpect(jsonPath("$.roles[0]").value("OWNER"));
    }

    @Test
    @DisplayName("/me rejects a request with no token")
    void meRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("the same organization slug cannot be registered twice")
    void slugMustBeUnique() throws Exception {
        String slug = uniqueSlug();
        register(slug, "first@acme.test", "correct-horse-battery");

        String duplicate = """
                {
                  "organizationName": "Impostor Inc",
                  "organizationSlug": "%s",
                  "email": "second@acme.test",
                  "password": "correct-horse-battery",
                  "displayName": "Someone Else"
                }""".formatted(slug);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(duplicate))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("resource_conflict"));
    }

    @Test
    @DisplayName("login fails identically for a wrong password and an unknown account")
    void loginFailuresAreIndistinguishable() throws Exception {
        String slug = uniqueSlug();
        register(slug, "ada@acme.test", "correct-horse-battery");

        String wrongPassword = """
                {"organizationSlug":"%s","email":"ada@acme.test","password":"wrong-password-here"}"""
                .formatted(slug);
        String unknownUser = """
                {"organizationSlug":"%s","email":"nobody@acme.test","password":"correct-horse-battery"}"""
                .formatted(slug);

        // Identical status and code: otherwise an attacker can enumerate which
        // email addresses hold accounts.
        for (String body : new String[] { wrongPassword, unknownUser }) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("invalid_credentials"));
        }
    }

    @Test
    @DisplayName("refresh rotates the token, and replaying the old one is rejected")
    void refreshRotatesAndDetectsReplay() throws Exception {
        String slug = uniqueSlug();
        String initial = register(slug, "ada@acme.test", "correct-horse-battery");
        String originalRefresh = field(initial, "$.refreshToken");

        String rotatedBody = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(originalRefresh)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String rotatedRefresh = field(rotatedBody, "$.refreshToken");
        assertThat(rotatedRefresh)
                .as("refresh must rotate, not reissue the same value")
                .isNotEqualTo(originalRefresh);

        // Replaying the consumed token must fail...
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(originalRefresh)))
                .andExpect(status().isUnauthorized());

        // ...and, because a replay implies theft, it also kills the rotated
        // token that the legitimate client is holding.
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(rotatedRefresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a short password is rejected with field-level detail")
    void rejectsWeakPassword() throws Exception {
        String body = """
                {
                  "organizationName": "Acme Corporation",
                  "organizationSlug": "%s",
                  "email": "ada@acme.test",
                  "password": "short",
                  "displayName": "Ada Lovelace"
                }""".formatted(uniqueSlug());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
    }

    @Test
    @DisplayName("an invalid organization slug is rejected")
    void rejectsMalformedSlug() throws Exception {
        String body = """
                {
                  "organizationName": "Acme Corporation",
                  "organizationSlug": "Not A Valid Slug!",
                  "email": "ada@acme.test",
                  "password": "correct-horse-battery",
                  "displayName": "Ada Lovelace"
                }""";

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.organizationSlug").isNotEmpty());
    }

    @Test
    @DisplayName("the JWKS endpoint is public and exposes no private key")
    void jwksIsPublicAndSafe() throws Exception {
        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }
}
