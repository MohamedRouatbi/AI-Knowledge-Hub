package com.aihub.document.repository;

import com.aihub.document.domain.Document;
import com.aihub.document.domain.DocumentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Every method takes {@code tenantId} as its first argument, deliberately.
 *
 * <p>There is no {@code findById(UUID)} in this interface's vocabulary — using
 * the inherited one would fetch another tenant's document given only a guessed
 * or leaked id. Callers must go through {@link #findByIdAndTenantId}.
 */
public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<Document> findByTenantIdAndStatusIn(UUID tenantId,
                                             Collection<DocumentStatus> statuses,
                                             Pageable pageable);

    long countByTenantIdAndStatusIn(UUID tenantId, Collection<DocumentStatus> statuses);
}
