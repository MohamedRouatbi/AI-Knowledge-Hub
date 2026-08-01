package com.aihub.document.web.dto;

import com.aihub.document.domain.Document;
import com.aihub.document.domain.DocumentStatus;
import com.aihub.document.domain.DocumentVersion;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record DocumentSummary(
            UUID id,
            String title,
            DocumentStatus status,
            int currentVersion,
            Instant createdAt,
            Instant updatedAt) {

        public static DocumentSummary from(Document document) {
            return new DocumentSummary(
                    document.getId(), document.getTitle(), document.getStatus(),
                    document.getCurrentVersion(), document.getCreatedAt(), document.getUpdatedAt());
        }
    }

    public record VersionSummary(
            UUID id,
            int versionNo,
            String originalFilename,
            String contentType,
            long sizeBytes,
            String checksumSha256,
            DocumentVersion.ExtractionStatus extractionStatus,
            String extractionError,
            int extractedCharacters,
            Instant createdAt) {

        public static VersionSummary from(DocumentVersion version) {
            String text = version.getExtractedText();
            return new VersionSummary(
                    version.getId(), version.getVersionNo(), version.getOriginalFilename(),
                    version.getContentType(), version.getSizeBytes(), version.getChecksumSha256(),
                    version.getExtractionStatus(), version.getExtractionError(),
                    text == null ? 0 : text.length(),
                    version.getCreatedAt());
        }
    }

    /**
     * Note the absence of {@code extractedText}: it can run to millions of
     * characters and no client needs it inline. Phase 3 consumes it internally.
     */
    public record DocumentDetail(
            DocumentSummary document,
            List<VersionSummary> versions) {

        public static DocumentDetail of(Document document, List<DocumentVersion> versions) {
            return new DocumentDetail(
                    DocumentSummary.from(document),
                    versions.stream().map(VersionSummary::from).toList());
        }
    }

    public record UpdateStatusRequest(@NotNull DocumentStatus status) {
    }
}
