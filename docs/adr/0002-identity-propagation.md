# ADR 0002 — Multi-tenancy model and identity propagation

- **Status:** Accepted
- **Date:** 2026-07-31
- **Phase:** P0 (implemented progressively from P1)

## Context

The platform is multi-tenant, and every service needs to know which tenant and
user a request belongs to. Two decisions had to be made before any schema or
service exists, because retrofitting either is expensive.

## Decision 1 — Tenant isolation by discriminator column

Every tenant-scoped table carries a `tenant_id` column. Not schema-per-tenant,
not database-per-tenant.

**Why:** schema-per-tenant multiplies migration cost by the tenant count and
makes cross-tenant analytics (an explicit product feature) painful. The
discriminator model scales to the tenant counts this platform targets, and
Postgres Row Level Security remains available later if we need enforcement in
the database rather than the application.

**Cost, stated plainly:** isolation now depends on application correctness. A
single query missing its `tenant_id` predicate is a cross-tenant data leak.
This is mitigated by `TenantContext.require()` throwing rather than returning
an empty value, and by tenant-scoped repositories being the only sanctioned
data access path.

## Decision 2 — The gateway validates the JWT; services trust headers

`gateway-service` validates the JWT once, then forwards identity downstream as
plain headers:

- `X-Hub-Tenant-Id`
- `X-Hub-User-Id`
- `X-Hub-Roles`
- `X-Hub-Correlation-Id`

**Why:** re-parsing and re-verifying the token in all seven services duplicates
crypto work per hop and spreads key distribution across the fleet.

**This is only safe under one invariant:**

> The gateway MUST strip every inbound `X-Hub-*` header before routing.

Without it, any external caller can set `X-Hub-Tenant-Id` and read another
tenant's data. The constant `HubHeaders.INTERNAL_PREFIX` exists for this strip,
and the gateway filter that performs it must ship with a test that asserts a
spoofed header is dropped. Services must additionally never be reachable from
outside the cluster network.

## Consequences

- `TenantContextFilter` binds the tenant per request and clears it in a
  `finally` block — a stale `ThreadLocal` on a pooled or virtual thread would
  expose one tenant's id to the next caller.
- The correlation id is generated at the edge when absent and echoed back on
  every response, so a user-reported error maps to log lines across all hops.
