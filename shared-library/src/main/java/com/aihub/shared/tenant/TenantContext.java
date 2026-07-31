package com.aihub.shared.tenant;

import java.util.Optional;

/**
 * Holds the tenant that owns the request currently being processed.
 *
 * <p>Multi-tenancy uses a discriminator column ({@code tenant_id}) rather than
 * schema- or database-per-tenant. Every tenant-scoped query is expected to be
 * filtered by the value held here, so a leak in this class is a cross-tenant
 * data leak. Two rules follow from that:
 *
 * <ul>
 *   <li>Only {@link TenantContextFilter} (or a test) should ever call
 *       {@link #set(String)} — application code reads, never writes.</li>
 *   <li>{@link #clear()} must run in a {@code finally} block. Both Tomcat's
 *       platform-thread pool and virtual threads can outlive a request in ways
 *       that would otherwise expose one tenant's id to the next caller.</li>
 * </ul>
 */
public final class TenantContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(String tenantId) {
        CURRENT.set(tenantId);
    }

    /** The current tenant, or empty when the request is unauthenticated/public. */
    public static Optional<String> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    /**
     * The current tenant, failing loudly when absent.
     *
     * <p>Use this in tenant-scoped repositories and services: returning "no
     * tenant" silently would widen a query to every tenant's rows, so an
     * exception is the safe failure mode.
     */
    public static String require() {
        String tenantId = CURRENT.get();
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalStateException(
                    "No tenant bound to the current thread. A tenant-scoped operation ran "
                            + "outside a tenant-resolved request.");
        }
        return tenantId;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
