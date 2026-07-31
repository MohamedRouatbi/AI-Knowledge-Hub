package com.aihub.shared.security;

/**
 * Header and JWT claim names shared across every service.
 *
 * <p>The {@code X-Hub-*} headers are <strong>internal</strong>: the gateway
 * validates the JWT and then forwards identity as plain headers so downstream
 * services do not each re-parse the token. That is only safe while these
 * headers cannot be set by an outside caller, so the gateway must strip any
 * inbound {@code X-Hub-*} header before routing. See
 * docs/adr/0002-identity-propagation.md.
 */
public final class HubHeaders {

    /** Tenant that owns the request. Populated by the gateway from the JWT. */
    public static final String TENANT_ID = "X-Hub-Tenant-Id";

    /** Authenticated user id. Populated by the gateway from the JWT subject. */
    public static final String USER_ID = "X-Hub-User-Id";

    /** Comma-separated roles. Populated by the gateway from the JWT. */
    public static final String ROLES = "X-Hub-Roles";

    /** Correlates one client request across every service hop and log line. */
    public static final String CORRELATION_ID = "X-Hub-Correlation-Id";

    /** Prefix used to detect and strip spoofed internal headers at the edge. */
    public static final String INTERNAL_PREFIX = "X-Hub-";

    private HubHeaders() {
    }

    /** JWT claim names issued by auth-service. */
    public static final class Claims {
        public static final String TENANT_ID = "tenant_id";
        public static final String ROLES = "roles";
        public static final String TOKEN_TYPE = "token_type";

        private Claims() {
        }
    }
}
