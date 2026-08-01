# ADR 0006 — Document storage, versioning and lifecycle

- **Status:** Accepted
- **Date:** 2026-08-01
- **Phase:** P2

## Context

`document-service` stores uploaded files, keeps their history, and extracts the
text that Phase 3 will chunk and embed. Several choices here are hard to change
once real documents exist, so they are recorded now.

## Decision 1 — Bytes in MinIO, metadata in PostgreSQL

Files go to object storage; only metadata and extracted text go in the
database. Object keys are `{tenantId}/{documentId}/{versionId}`.

Leading the key with the tenant means one tenant's objects share a prefix,
which makes per-tenant lifecycle rules, storage accounting (an explicit
analytics feature) and bulk export straightforward later.

## Decision 2 — Versions are append-only

Uploading replacement content never mutates an existing version; it appends a
new one and moves the `current_version` pointer.

**Why it matters beyond good hygiene:** the AI assistant answers with citations.
If content could be overwritten in place, every previously issued citation would
silently start pointing at different text, and an answer could no longer be
audited against what actually produced it. Append-only keeps citations
resolvable to exact bytes.

## Decision 3 — Deletion is soft

`DELETED` hides a document from every read path but retains the bytes. A hard
delete would retroactively break citations in answers already given. Purging is
a separate, deliberate retention job, not a side effect of a user clicking
delete.

A soft-deleted document returns **404**, not 403 or 410 — a distinct status
would confirm the id exists.

## Decision 4 — Extraction failure does not fail the upload

A file whose text cannot be extracted — a scanned PDF with no text layer, an
unsupported format — is still stored, and the version is marked
`extraction_status = FAILED` with the reason.

The bytes are safe and downloadable; only the text-derived features (search,
RAG) are unavailable for that version. Rejecting the upload would lose the
user's file over a limitation that OCR resolves in a later phase.

## Decision 5 — `tenant_id` is denormalised onto `document_versions`

It could be reached by joining `documents`. Storing it costs one column and
buys a direct tenant predicate on every version query, so forgetting a join
cannot silently widen a query across tenants.

This is defence for the risk ADR 0002 accepted: with a discriminator column,
isolation depends entirely on application correctness. `DocumentFlowIT` spends
four of its fifteen tests on cross-tenant access precisely because nothing else
would catch a regression here.

## Decision 6 — Duplicate content is rejected, not silently deduplicated

Re-uploading byte-identical content to the same document returns **409** with
the existing version number, rather than creating a redundant version or
quietly succeeding. Almost always a double-submit; telling the user is more
useful than hiding it.

## Decision 7 — Downloads are always `Content-Disposition: attachment`

Never `inline`. Users upload HTML and SVG, and serving those inline would
execute attacker-controlled script on our own origin.

## Consequence

Uploads are held fully in memory while hashing and parsing, so
`aihub.storage.max-file-size` (50 MB) is a heap constraint as much as a product
one. Streaming uploads straight to MinIO with incremental hashing is the
upgrade path when file sizes justify it.
