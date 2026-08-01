package com.aihub.auth.repository;

import com.aihub.auth.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Email is unique per tenant, so the tenant is part of the lookup key.
     *
     * <p>There is deliberately no {@code findByEmail}: it would search across
     * every tenant and is the exact shape of a cross-tenant data leak.
     */
    Optional<User> findByTenantIdAndEmailIgnoreCase(UUID tenantId, String email);

    boolean existsByTenantIdAndEmailIgnoreCase(UUID tenantId, String email);
}
