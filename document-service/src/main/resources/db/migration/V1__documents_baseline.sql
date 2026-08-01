-- Baseline schema for document-service. Owns the `documents` schema exclusively.

CREATE TABLE documents (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    title           VARCHAR(500) NOT NULL,
    status          VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',

    -- Highest version number that exists; 0 until the first upload lands.
    current_version INTEGER      NOT NULL DEFAULT 0,

    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Every listing is tenant-scoped and status-filtered, so lead with both.
CREATE INDEX idx_documents_tenant_status ON documents (tenant_id, status, created_at DESC);

CREATE TABLE document_versions (
    id                UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id       UUID          NOT NULL REFERENCES documents (id) ON DELETE CASCADE,

    -- Denormalised from documents. Costs one column; buys a tenant predicate
    -- on version queries without a join, so a missing join cannot silently
    -- widen a query across tenants.
    tenant_id         UUID          NOT NULL,

    version_no        INTEGER       NOT NULL,
    original_filename VARCHAR(500)  NOT NULL,
    content_type      VARCHAR(255)  NOT NULL,
    size_bytes        BIGINT        NOT NULL,

    -- SHA-256 of the bytes: integrity checking, and lets a re-upload of
    -- identical content be recognised rather than blindly stored again.
    checksum_sha256   VARCHAR(64)   NOT NULL,

    -- Object key in MinIO: {tenantId}/{documentId}/{versionId}
    storage_key       VARCHAR(1024) NOT NULL,

    extracted_text    TEXT,
    extraction_status VARCHAR(32)   NOT NULL DEFAULT 'PENDING',
    extraction_error  VARCHAR(1000),

    uploaded_by       UUID          NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uq_document_version UNIQUE (document_id, version_no)
);

CREATE INDEX idx_versions_document ON document_versions (document_id, version_no DESC);
CREATE INDEX idx_versions_tenant ON document_versions (tenant_id);
-- Supports finding work for the extraction retry path.
CREATE INDEX idx_versions_extraction_status ON document_versions (extraction_status)
    WHERE extraction_status <> 'SUCCEEDED';
