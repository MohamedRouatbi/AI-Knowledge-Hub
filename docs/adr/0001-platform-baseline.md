# ADR 0001 — Platform baseline and version pins

- **Status:** Accepted
- **Date:** 2026-07-31
- **Phase:** P0

## Context

The project targets Java 21, Spring Boot, Spring Cloud Gateway and Spring AI.
These four move on independent release trains, and picking "the latest of each"
does not produce a working combination.

Checking Maven's authoritative `maven-metadata.xml` (the `search.maven.org`
index was months out of date) showed:

| Artifact | Latest release |
|---|---|
| `spring-boot-starter-parent` | 4.1.0 |
| `spring-cloud-dependencies` | 2025.1.2 |
| `spring-ai-bom` | 2.0.0 |

Reading `spring-cloud-dependencies-2025.1.2.pom` revealed it pins
`spring-boot.version = 4.0.7` — **not** 4.1.0.

## Decision

Pin **Spring Boot 4.0.7**, **Spring Cloud 2025.1.2**, **Spring AI 2.0.0**, on
**Java 21**.

We follow Spring Cloud's own Boot pin rather than the newest Boot release.
Spring Cloud Gateway is the single entry point for every request in this
architecture; a Gateway/Boot mismatch is a class of failure that surfaces late,
at runtime, in the least debuggable component. One patch release of Boot is not
worth that risk.

Java is set to 21 explicitly — `spring-boot-starter-parent` still defaults
`java.version` to 17.

## Consequences

- Upgrading Boot means first checking what the next Spring Cloud train pins.
- All three versions live as properties in the root `pom.xml`; no module
  overrides them.
- Boot 4 was verified (by inspecting the shipped jar, not by assumption) to
  still use `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  and to keep the condition annotations in
  `org.springframework.boot.autoconfigure.condition`.
