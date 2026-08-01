package com.aihub.document.service;

import com.aihub.document.config.StorageProperties;
import com.aihub.document.domain.Document;
import com.aihub.document.domain.DocumentStatus;
import com.aihub.document.domain.DocumentVersion;
import com.aihub.document.repository.DocumentRepository;
import com.aihub.document.repository.DocumentVersionRepository;
import com.aihub.document.web.Caller;
import com.aihub.shared.api.PageResponse;
import com.aihub.shared.error.ApiException;
import com.aihub.shared.error.ErrorCode;
import com.aihub.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    /** What a normal listing shows: everything except soft-deleted rows. */
    private static final EnumSet<DocumentStatus> VISIBLE =
            EnumSet.of(DocumentStatus.ACTIVE, DocumentStatus.ARCHIVED);

    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final ObjectStorageService storage;
    private final TextExtractionService extraction;
    private final StorageProperties properties;

    public DocumentService(DocumentRepository documents,
                           DocumentVersionRepository versions,
                           ObjectStorageService storage,
                           TextExtractionService extraction,
                           StorageProperties properties) {
        this.documents = documents;
        this.versions = versions;
        this.storage = storage;
        this.extraction = extraction;
        this.properties = properties;
    }

    // --- Commands ---------------------------------------------------------

    @Transactional
    public Document create(String title, MultipartFile file, Caller caller) {
        caller.requireWriteAccess();
        UUID tenantId = currentTenant();

        String resolvedTitle = (title == null || title.isBlank())
                ? originalFilename(file)
                : title.trim();

        Document document = documents.save(new Document(tenantId, resolvedTitle, caller.userId()));
        storeVersion(document, file, caller);
        return document;
    }

    @Transactional
    public Document addVersion(UUID documentId, MultipartFile file, Caller caller) {
        caller.requireWriteAccess();
        Document document = requireWritable(documentId);
        storeVersion(document, file, caller);
        return document;
    }

    @Transactional
    public Document updateStatus(UUID documentId, DocumentStatus status, Caller caller) {
        caller.requireWriteAccess();
        Document document = requireDocument(documentId);
        document.setStatus(status);
        return documents.save(document);
    }

    /** Soft delete — the bytes survive so existing citations stay resolvable. */
    @Transactional
    public void delete(UUID documentId, Caller caller) {
        caller.requireWriteAccess();
        Document document = requireDocument(documentId);
        document.setStatus(DocumentStatus.DELETED);
        documents.save(document);
        log.info("Soft-deleted document {} for tenant {}", documentId, document.getTenantId());
    }

    // --- Queries ----------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<Document> list(int page, int size) {
        UUID tenantId = currentTenant();
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        var result = documents.findByTenantIdAndStatusIn(tenantId, VISIBLE, pageable);

        return PageResponse.of(result.getContent(), page, size, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Document requireDocument(UUID documentId) {
        UUID tenantId = currentTenant();
        Document document = documents.findByIdAndTenantId(documentId, tenantId)
                .orElseThrow(() -> ApiException.notFound("Document", documentId));

        // A soft-deleted document reads as absent. Reporting 410 or 403 would
        // confirm the id exists, which is information the caller should not get.
        if (!document.isReadable()) {
            throw ApiException.notFound("Document", documentId);
        }
        return document;
    }

    @Transactional(readOnly = true)
    public List<DocumentVersion> versionsOf(UUID documentId) {
        Document document = requireDocument(documentId);
        return versions.findByDocumentIdAndTenantIdOrderByVersionNoDesc(
                document.getId(), document.getTenantId());
    }

    @Transactional(readOnly = true)
    public DocumentVersion requireVersion(UUID documentId, Integer versionNo) {
        Document document = requireDocument(documentId);
        int wanted = versionNo == null ? document.getCurrentVersion() : versionNo;

        return versions.findByDocumentIdAndTenantIdAndVersionNo(
                        document.getId(), document.getTenantId(), wanted)
                .orElseThrow(() -> ApiException.notFound("Document version", wanted));
    }

    public byte[] contentOf(DocumentVersion version) {
        return storage.get(version.getStorageKey());
    }

    // --- Internals --------------------------------------------------------

    private Document requireWritable(UUID documentId) {
        Document document = requireDocument(documentId);
        if (document.getStatus() == DocumentStatus.ARCHIVED) {
            throw ApiException.conflict(
                    "Archived documents cannot receive new versions",
                    Map.of("documentId", documentId.toString(), "status", document.getStatus().name()));
        }
        return document;
    }

    private void storeVersion(Document document, MultipartFile file, Caller caller) {
        byte[] content = readWithinLimit(file);
        String checksum = sha256(content);

        versions.findFirstByDocumentIdAndTenantIdAndChecksumSha256(
                        document.getId(), document.getTenantId(), checksum)
                .ifPresent(existing -> {
                    throw ApiException.conflict(
                            "This exact content is already stored as version %d"
                                    .formatted(existing.getVersionNo()),
                            Map.of("existingVersion", existing.getVersionNo(),
                                    "checksumSha256", checksum));
                });

        int versionNo = document.nextVersionNumber();
        UUID versionId = UUID.randomUUID();
        String key = ObjectStorageService.storageKey(document.getTenantId(), document.getId(), versionId);
        String contentType = resolveContentType(file);

        storage.put(key, content, contentType);
        try {
            DocumentVersion version = new DocumentVersion(
                    document.getId(), document.getTenantId(), versionNo,
                    originalFilename(file), contentType, content.length, checksum, key, caller.userId());

            // Extraction failing must not fail the upload: the bytes are stored
            // and downloadable either way, only the text features are lost.
            TextExtractionService.Result result = extraction.extract(content, originalFilename(file));
            if (result.success()) {
                version.extractionSucceeded(result.text());
            } else {
                version.extractionFailed(result.error());
            }

            versions.save(version);
            documents.save(document);
        } catch (RuntimeException ex) {
            // The object landed but the row did not; drop the orphan so storage
            // does not accumulate bytes nothing references.
            storage.deleteQuietly(key);
            throw ex;
        }
    }

    private byte[] readWithinLimit(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.validation("An empty file cannot be uploaded", Map.of("field", "file"));
        }
        long max = properties.getMaxFileSize().toBytes();
        if (file.getSize() > max) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE,
                    "File exceeds the %d MB limit".formatted(max / (1024 * 1024)),
                    Map.of("sizeBytes", file.getSize(), "maxBytes", max));
        }
        try {
            return file.getBytes();
        } catch (Exception ex) {
            throw ApiException.validation("Could not read the uploaded file", Map.of("field", "file"));
        }
    }

    private static String resolveContentType(MultipartFile file) {
        String declared = file.getContentType();
        // Browsers frequently send this for anything they do not recognise;
        // Tika still detects the real format from the bytes during extraction.
        return (declared == null || declared.isBlank()) ? "application/octet-stream" : declared;
    }

    private static String originalFilename(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "untitled";
        }
        // Defend against path traversal in a client-supplied filename.
        return name.replace('\\', '/').substring(name.replace('\\', '/').lastIndexOf('/') + 1);
    }

    /**
     * The tenant bound to this request, as a UUID.
     *
     * <p>{@code TenantContext} keeps the tenant as an opaque String so
     * shared-library stays agnostic about identifier format; this service's
     * schema uses UUIDs, so the conversion happens here. A malformed value
     * means a forged or corrupted header, not a user error.
     */
    private static UUID currentTenant() {
        String raw = TenantContext.require();
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.TENANT_MISMATCH, "Tenant identifier is not a valid UUID");
        }
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

}
