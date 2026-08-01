package com.aihub.document.repository;

import com.aihub.document.domain.DocumentVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {

    List<DocumentVersion> findByDocumentIdAndTenantIdOrderByVersionNoDesc(UUID documentId, UUID tenantId);

    Optional<DocumentVersion> findByDocumentIdAndTenantIdAndVersionNo(UUID documentId, UUID tenantId, int versionNo);

    /** Used to spot a re-upload of byte-identical content. */
    Optional<DocumentVersion> findFirstByDocumentIdAndTenantIdAndChecksumSha256(
            UUID documentId, UUID tenantId, String checksumSha256);
}
