package com.aihub.auth.domain;

/**
 * Roles a user can hold within one tenant.
 *
 * <p>Stored as the enum name, so constants must not be renamed once released.
 * Spring Security authorities are these names prefixed with {@code ROLE_}.
 */
public enum Role {

    /** Created the tenant. Cannot be removed by other administrators. */
    OWNER,

    /** Manages users and workspace settings. */
    ADMIN,

    /** Uploads documents and uses the AI assistant. */
    MEMBER,

    /** Read-only: may search and read, may not upload or modify. */
    VIEWER;

    public String authority() {
        return "ROLE_" + name();
    }
}
