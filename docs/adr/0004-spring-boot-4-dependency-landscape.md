# ADR 0004 — Spring Boot 4 dependency landscape

- **Status:** Accepted
- **Date:** 2026-08-01
- **Phase:** P1

## Context

Spring Boot 4 restructured auto-configuration into per-technology modules, and
several ecosystem libraries renamed artifacts in the same window. Most of these
changes do **not** produce a helpful error: the usual symptom is a missing bean,
a silently ignored configuration block, or a feature that simply never runs.

Every item below cost a build cycle during P1 and is recorded so it costs
nothing in P2–P7.

## Findings

### 1. Auto-configuration is no longer a single module

Putting a library on the classpath no longer wires it up. Boot 4 splits
auto-configuration per technology (`org.springframework.boot.hibernate.autoconfigure`,
`...webmvc.autoconfigure`, and so on).

**Concretely:** `org.flywaydb:flyway-core` alone gives you Flyway classes and
*no* Flyway. Migrations never run, nothing is logged, and the first symptom is
Hibernate failing schema validation on a table that was never created. The fix
is `org.springframework.boot:spring-boot-starter-flyway`.

> **Rule for later phases: depend on the Boot starter, not the raw library.**

### 2. MockMvc test support moved out of `spring-boot-starter-test`

`@AutoConfigureMockMvc` is no longer in `spring-boot-test-autoconfigure` — that
jar contains no MockMvc classes at all. It now lives at
`org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`,
supplied by `spring-boot-starter-webmvc-test`.

### 3. Jackson 3

Boot 4 ships Jackson 3, whose root package is `tools.jackson.*`. There is no
`com.fasterxml.jackson.databind.ObjectMapper` bean to inject. Tests here use
JsonPath instead, which is independent of the Jackson generation.

### 4. Spring Cloud Gateway artifact and property renames

- `spring-cloud-starter-gateway` has **no 5.x release**. The reactive server
  starter is `spring-cloud-starter-gateway-server-webflux`.
- The configuration prefix moved to `spring.cloud.gateway.server.webflux.*`.
  A pre-5.x `spring.cloud.gateway.routes:` block is silently ignored — the
  application starts happily and routes nothing.

### 5. Testcontainers 2.x

- Boot 4 depends on Testcontainers 2.x but does **not** import its BOM, so we
  import `testcontainers-bom` ourselves.
- Every module was renamed: `org.testcontainers:postgresql` →
  `org.testcontainers:testcontainers-postgresql`. The old coordinate still
  resolves, but stops at 1.21.4 — a different, incompatible generation.
- Container classes are no longer self-generic: `PostgreSQLContainer<?>` is now
  just `PostgreSQLContainer`.

### 6. Spring Data does not detect nested repository interfaces

Grouping repositories as nested interfaces inside a holder class compiles and
looks tidy, but Spring Data never creates the beans, and the failure surfaces
as `NoSuchBeanDefinitionException` at context startup. Repositories are
top-level interfaces, one per file.

## Consequence

Version and artifact choices are verified against
`repo1.maven.org/.../maven-metadata.xml` and against the shipped jars, not
against memory or `search.maven.org` (whose index lagged by several months
during P0).
