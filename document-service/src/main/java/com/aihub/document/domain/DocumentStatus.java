package com.aihub.document.domain;

/**
 * Document lifecycle.
 *
 * <p>Deletion is soft. Stored bytes are what an AI answer's citations point at,
 * so a hard delete would retroactively break every answer that ever cited the
 * document. Purging is a separate, deliberate retention job.
 */
public enum DocumentStatus {

    /** Normal: searchable, retrievable, available to the AI assistant. */
    ACTIVE,

    /** Retained and retrievable, but excluded from search and RAG retrieval. */
    ARCHIVED,

    /** Soft-deleted: hidden from every read path, bytes retained for now. */
    DELETED
}
