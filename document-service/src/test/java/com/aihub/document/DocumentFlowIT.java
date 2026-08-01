package com.aihub.document;

import com.aihub.shared.security.HubHeaders;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
// Spring 7 split the builder hierarchy: the multipart builder is no longer a
// subtype of MockHttpServletRequestBuilder, so the shared base is the only
// type that accepts both.
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Document lifecycle against real PostgreSQL and real MinIO.
 *
 * <p>The tenant-isolation cases are the important ones. Isolation here is
 * enforced entirely in application code (ADR 0002 chose a discriminator column
 * over schema-per-tenant), so a single query missing its {@code tenant_id}
 * predicate is a cross-tenant data leak with nothing else to catch it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DocumentFlowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Container
    static MinIOContainer minio = new MinIOContainer("minio/minio:latest");

    /** MinIO has no Boot service-connection support, so wire it by hand. */
    @DynamicPropertySource
    static void storageProperties(DynamicPropertyRegistry registry) {
        registry.add("aihub.storage.endpoint", minio::getS3URL);
        registry.add("aihub.storage.access-key", minio::getUserName);
        registry.add("aihub.storage.secret-key", minio::getPassword);
        registry.add("aihub.storage.bucket", () -> "aihub-test-documents");
    }

    @Autowired
    private MockMvc mockMvc;

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID TENANT_B = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();

    // --- helpers ----------------------------------------------------------

    /** Adds the identity headers the gateway would have set. */
    private <T extends AbstractMockHttpServletRequestBuilder<T>> T asUser(
            T request, UUID tenantId, UUID userId, String roles) {
        return request
                .header(HubHeaders.TENANT_ID, tenantId.toString())
                .header(HubHeaders.USER_ID, userId.toString())
                .header(HubHeaders.ROLES, roles);
    }

    private MockMultipartFile file(String name, String content) {
        return new MockMultipartFile("file", name, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    /** @return the new document's id */
    private String upload(UUID tenantId, UUID userId, String filename, String content) throws Exception {
        String body = mockMvc.perform(asUser(
                        multipart("/api/v1/documents").file(file(filename, content)),
                        tenantId, userId, "MEMBER"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.document.id");
    }

    // --- tenant isolation -------------------------------------------------

    @Test
    @DisplayName("another tenant cannot read a document, even with its exact id")
    void documentsAreInvisibleAcrossTenants() throws Exception {
        String id = upload(TENANT_A, USER_A, "secret-strategy.txt", "Project Helios launches in Q3.");

        // 404, not 403: confirming the id exists would already leak something.
        mockMvc.perform(asUser(get("/api/v1/documents/" + id), TENANT_B, USER_B, "OWNER"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("another tenant cannot download the stored bytes")
    void contentIsInvisibleAcrossTenants() throws Exception {
        String id = upload(TENANT_A, USER_A, "secret-strategy.txt", "Project Helios launches in Q3.");

        mockMvc.perform(asUser(get("/api/v1/documents/" + id + "/content"), TENANT_B, USER_B, "OWNER"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("listings never include another tenant's documents")
    void listingIsTenantScoped() throws Exception {
        upload(TENANT_A, USER_A, "tenant-a-only.txt", "Belongs to A. " + UUID.randomUUID());

        String body = mockMvc.perform(asUser(get("/api/v1/documents"), TENANT_B, USER_B, "OWNER"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("tenant-a-only.txt");
    }

    @Test
    @DisplayName("another tenant cannot delete a document")
    void deleteIsTenantScoped() throws Exception {
        String id = upload(TENANT_A, USER_A, "keep-me.txt", "Important. " + UUID.randomUUID());

        mockMvc.perform(asUser(delete("/api/v1/documents/" + id), TENANT_B, USER_B, "OWNER"))
                .andExpect(status().isNotFound());

        // ...and the real owner still has it.
        mockMvc.perform(asUser(get("/api/v1/documents/" + id), TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isOk());
    }

    // --- gateway contract -------------------------------------------------

    @Test
    @DisplayName("a request without gateway identity headers is rejected")
    void requiresGatewayIdentityHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthenticated"));
    }

    @Test
    @DisplayName("a tenant header without a user header is still rejected")
    void requiresBothIdentityHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/documents").header(HubHeaders.TENANT_ID, TENANT_A.toString()))
                .andExpect(status().isUnauthorized());
    }

    // --- upload, versioning, extraction -----------------------------------

    @Test
    @DisplayName("uploading creates version 1 and extracts its text")
    void uploadCreatesFirstVersion() throws Exception {
        mockMvc.perform(asUser(
                        multipart("/api/v1/documents")
                                .file(file("handbook.txt", "Annual leave is 25 days. " + UUID.randomUUID())),
                        TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.document.currentVersion").value(1))
                .andExpect(jsonPath("$.document.status").value("ACTIVE"))
                .andExpect(jsonPath("$.versions[0].versionNo").value(1))
                .andExpect(jsonPath("$.versions[0].extractionStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.versions[0].checksumSha256").isNotEmpty());
    }

    @Test
    @DisplayName("uploading again appends version 2 rather than overwriting version 1")
    void secondUploadAppendsVersion() throws Exception {
        String id = upload(TENANT_A, USER_A, "policy.txt", "Version one text. " + UUID.randomUUID());

        mockMvc.perform(asUser(
                        multipart("/api/v1/documents/" + id + "/versions")
                                .file(file("policy.txt", "Version two text. " + UUID.randomUUID())),
                        TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.document.currentVersion").value(2));

        // Version 1 must still be retrievable — citations point at exact bytes.
        String v1 = mockMvc.perform(asUser(get("/api/v1/documents/" + id + "/content?version=1"),
                        TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(v1).contains("Version one text");
    }

    @Test
    @DisplayName("re-uploading byte-identical content is rejected as a duplicate")
    void duplicateContentIsRejected() throws Exception {
        String content = "Identical content. " + UUID.randomUUID();
        String id = upload(TENANT_A, USER_A, "dup.txt", content);

        mockMvc.perform(asUser(
                        multipart("/api/v1/documents/" + id + "/versions").file(file("dup.txt", content)),
                        TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("resource_conflict"));
    }

    @Test
    @DisplayName("download returns the stored bytes verbatim, as an attachment")
    void downloadReturnsStoredBytes() throws Exception {
        String original = "Downloadable body. " + UUID.randomUUID();
        String id = upload(TENANT_A, USER_A, "report.txt", original);

        String downloaded = mockMvc.perform(
                        asUser(get("/api/v1/documents/" + id + "/content"), TENANT_A, USER_A, "VIEWER"))
                .andExpect(status().isOk())
                // 'attachment' matters: inline would execute uploaded HTML or
                // SVG on our own origin.
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")))
                .andReturn().getResponse().getContentAsString();

        assertThat(downloaded).isEqualTo(original);
    }

    @Test
    @DisplayName("an unparseable upload still stores, marked as extraction FAILED")
    void unparseableFileStillStores() throws Exception {
        byte[] noise = new byte[256];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = (byte) (i * 41 % 253);
        }
        var binary = new MockMultipartFile("file", "scan.bin", "application/octet-stream", noise);

        mockMvc.perform(asUser(multipart("/api/v1/documents").file(binary), TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isCreated())
                // The bytes are safe; only the text-derived features are lost.
                .andExpect(jsonPath("$.versions[0].extractionStatus").value("FAILED"))
                .andExpect(jsonPath("$.versions[0].extractionError").isNotEmpty());
    }

    // --- RBAC and lifecycle -----------------------------------------------

    @Test
    @DisplayName("a VIEWER may read but may not upload")
    void viewerCannotUpload() throws Exception {
        mockMvc.perform(asUser(
                        multipart("/api/v1/documents").file(file("blocked.txt", "nope")),
                        TENANT_A, USER_A, "VIEWER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("access_denied"));
    }

    @Test
    @DisplayName("a VIEWER may not delete")
    void viewerCannotDelete() throws Exception {
        String id = upload(TENANT_A, USER_A, "protected.txt", "Content. " + UUID.randomUUID());

        mockMvc.perform(asUser(delete("/api/v1/documents/" + id), TENANT_A, USER_A, "VIEWER"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a soft-deleted document reads as absent")
    void softDeletedDocumentIsHidden() throws Exception {
        String id = upload(TENANT_A, USER_A, "temp.txt", "Temporary. " + UUID.randomUUID());

        mockMvc.perform(asUser(delete("/api/v1/documents/" + id), TENANT_A, USER_A, "OWNER"))
                .andExpect(status().isNoContent());

        mockMvc.perform(asUser(get("/api/v1/documents/" + id), TENANT_A, USER_A, "OWNER"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("an empty upload is rejected with a validation error")
    void rejectsEmptyUpload() throws Exception {
        var empty = new MockMultipartFile("file", "empty.txt", MediaType.TEXT_PLAIN_VALUE, new byte[0]);

        mockMvc.perform(asUser(multipart("/api/v1/documents").file(empty), TENANT_A, USER_A, "MEMBER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));
    }
}
