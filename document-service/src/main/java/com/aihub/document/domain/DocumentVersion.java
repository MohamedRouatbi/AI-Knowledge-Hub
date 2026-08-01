package com.aihub.document.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One immutable upload: the stored bytes plus whatever text we extracted.
 *
 * <p>Nothing here is edited after extraction completes. New content means a new
 * row, which is what makes citations stable.
 */
@Entity
@Table(name = "document_versions")
public class DocumentVersion {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    /** Denormalised from the parent so version queries filter by tenant directly. */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "version_no", nullable = false, updatable = false)
    private int versionNo;

    @Column(name = "original_filename", nullable = false, length = 500)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, length = 255)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "checksum_sha256", nullable = false, length = 64)
    private String checksumSha256;

    @Column(name = "storage_key", nullable = false, length = 1024)
    private String storageKey;

    @Column(name = "extracted_text", columnDefinition = "text")
    private String extractedText;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_status", nullable = false, length = 32)
    private ExtractionStatus extractionStatus = ExtractionStatus.PENDING;

    @Column(name = "extraction_error", length = 1000)
    private String extractionError;

    @Column(name = "uploaded_by", nullable = false, updatable = false)
    private UUID uploadedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DocumentVersion() {
        // for JPA
    }

    public DocumentVersion(UUID documentId, UUID tenantId, int versionNo, String originalFilename,
                           String contentType, long sizeBytes, String checksumSha256,
                           String storageKey, UUID uploadedBy) {
        this.id = UUID.randomUUID();
        this.documentId = documentId;
        this.tenantId = tenantId;
        this.versionNo = versionNo;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.checksumSha256 = checksumSha256;
        this.storageKey = storageKey;
        this.uploadedBy = uploadedBy;
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        createdAt = Instant.now();
    }

    public void extractionSucceeded(String text) {
        this.extractedText = text;
        this.extractionStatus = ExtractionStatus.SUCCEEDED;
        this.extractionError = null;
    }

    /**
     * Records a failed extraction without losing the upload.
     *
     * <p>An unparseable file is still a stored file: the bytes are safe and the
     * user can download them. Only the text-derived features (search, RAG) are
     * unavailable, so this is not a reason to fail the upload.
     */
    public void extractionFailed(String reason) {
        this.extractedText = null;
        this.extractionStatus = ExtractionStatus.FAILED;
        this.extractionError = truncate(reason, 1000);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    public UUID getId() {
        return id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getChecksumSha256() {
        return checksumSha256;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getExtractedText() {
        return extractedText;
    }

    public ExtractionStatus getExtractionStatus() {
        return extractionStatus;
    }

    public String getExtractionError() {
        return extractionError;
    }

    public UUID getUploadedBy() {
        return uploadedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public enum ExtractionStatus {
        PENDING, SUCCEEDED, FAILED
    }
}
