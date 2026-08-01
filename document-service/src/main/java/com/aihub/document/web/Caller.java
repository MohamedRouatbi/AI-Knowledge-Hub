package com.aihub.document.web;

import com.aihub.shared.error.ApiException;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The authenticated caller, as reported by the gateway's {@code X-Hub-*} headers.
 *
 * <p>Trusting these headers is sound only because the gateway strips any
 * inbound copies at the edge (ADR 0002) and these services are not routable
 * from outside the cluster.
 */
public record Caller(UUID userId, Set<String> roles) {

    private static final Set<String> WRITE_ROLES = Set.of("OWNER", "ADMIN", "MEMBER");

    public static Caller of(UUID userId, String rolesHeader) {
        Set<String> roles = rolesHeader == null || rolesHeader.isBlank()
                ? Set.of()
                : Arrays.stream(rolesHeader.split(","))
                        .map(String::trim)
                        .filter(role -> !role.isEmpty())
                        .map(role -> role.toUpperCase())
                        .collect(Collectors.toUnmodifiableSet());
        return new Caller(userId, roles);
    }

    public boolean canWrite() {
        return roles.stream().anyMatch(WRITE_ROLES::contains);
    }

    /** VIEWER may read but never upload, replace or delete. */
    public void requireWriteAccess() {
        if (!canWrite()) {
            throw ApiException.accessDenied("Your role does not permit modifying documents");
        }
    }
}
