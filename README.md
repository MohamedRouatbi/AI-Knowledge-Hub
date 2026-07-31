# AI Knowledge Hub

Enterprise platform for centralising, searching and reasoning over internal
company knowledge using LLMs and Retrieval-Augmented Generation.

> **Status: Phase 0 (foundation) complete.** The build, the shared library and
> the development data plane exist. No business service has been written yet.
> See [Roadmap](#roadmap) for what is real and what is not.

---

## Stack

| Layer | Choice | Notes |
|---|---|---|
| Language | Java 21 | |
| Framework | Spring Boot **4.0.7** | Pinned by Spring Cloud — see [ADR 0001](docs/adr/0001-platform-baseline.md) |
| Cloud | Spring Cloud **2025.1.2** | Gateway 5.0.2 |
| AI | Spring AI **2.0.0** | Provider not yet chosen — see below |
| Relational + vector | PostgreSQL 17 + pgvector | One container, both roles |
| Cache / rate limiting | Redis 8 | |
| Object storage | MinIO | S3-compatible |
| Frontend | Angular + Tailwind + PrimeNG | Phase 5 |

**The AI provider is deliberately still open.** All AI code targets Spring AI's
`ChatModel` / `EmbeddingModel` interfaces, so choosing Ollama, Mistral, OpenAI
or Anthropic is a dependency + profile change rather than a rewrite. Decided at
Phase 3.

---

## Prerequisites

- JDK 21
- Maven 3.9+
- Docker Desktop

> **Disk:** Docker's data root must live on a drive with room to spare. The
> images for Postgres, Redis, MinIO and later Kafka will not fit in a few GB.
> Move it via *Docker Desktop → Settings → Resources → Advanced → Disk image
> location*. Use the UI: it migrates existing data, whereas editing the
> settings file by hand orphans it.

## Getting started

```bash
cp .env.example .env          # then edit the passwords
mvn verify                    # build + test (no Docker needed)

docker compose -f infrastructure/docker-compose.dev.yml up -d
docker compose -f infrastructure/docker-compose.dev.yml ps
```

MinIO console: <http://localhost:9001>

Tear down, discarding all data:

```bash
docker compose -f infrastructure/docker-compose.dev.yml down -v
```

---

## Architecture

Seven services, each its own deployable with its own Postgres **schema**. They
share one Postgres instance in development, but never read each other's tables
— which keeps splitting them onto separate instances a configuration change.

```
                       ┌──────────────┐
   Angular SPA ───────▶│   gateway    │  validates JWT, strips X-Hub-*,
                       │   service    │  rate limits, routes
                       └──────┬───────┘
                              │  X-Hub-Tenant-Id / User-Id / Roles
        ┌──────────┬──────────┼──────────┬──────────────┐
        ▼          ▼          ▼          ▼              ▼
      auth      document     ai      analytics    notification
     service    service    service    service       service
        │          │          │          │              │
        └──────────┴────┬─────┴──────────┴──────────────┘
                        ▼
         PostgreSQL + pgvector  ·  Redis  ·  MinIO  ·  Kafka
```

Identity is verified **once**, at the gateway, then forwarded as headers. This
is only safe because the gateway strips inbound `X-Hub-*` headers — the
invariant and its rationale are in
[ADR 0002](docs/adr/0002-identity-propagation.md).

Multi-tenancy uses a `tenant_id` discriminator column, not schema-per-tenant.

### Running a subset

Seven JVMs plus Kafka plus Postgres will not fit comfortably in 16 GB. The
services are independent deployables specifically so you can run only the ones
the current phase needs.

---

## Roadmap

| Phase | Scope | Status |
|---|---|---|
| **P0** | Build, `shared-library`, dev data plane, CI | ✅ Done |
| **P1** | `auth-service` (JWT, RBAC, tenants) + `gateway-service` | Next |
| **P2** | `document-service` — MinIO, Tika, versioning, Kafka events | |
| **P3** | `ai-service` — chunk → embed → pgvector, RAG chat with citations | |
| **P4** | Hybrid search — vector + full-text via Reciprocal Rank Fusion | |
| **P5** | Angular frontend | |
| **P6** | Workspaces, notifications, analytics | |
| **P7** | Kubernetes + Helm, Prometheus/Grafana/Loki, OpenTelemetry | |

Each phase ends with something runnable end-to-end, not a layer.

Scope reductions from the original specification — dropping Elasticsearch,
choosing Spring AI over LangChain4j, removing the Python embedding service —
are recorded with their reasoning in
[ADR 0003](docs/adr/0003-scope-reductions.md).

---

## Modules

| Module | Purpose |
|---|---|
| [shared-library](shared-library/) | Error model (RFC 9457), `TenantContext`, internal headers, auto-configuration |
| [infrastructure](infrastructure/) | Compose data plane, Postgres init |
| [docs/adr](docs/adr/) | Architecture decision records |

`shared-library` auto-configures itself: putting it on a service's classpath
registers the tenant filter and the global exception handler with no
`@Import`. Because a wrong registration path fails *silently*, a test asserts
the wiring actually happens.

---

## Testing

```bash
mvn test                      # unit tests
mvn verify                    # unit + integration (*IT, Testcontainers)
```

`*IT` classes run under Failsafe, not Surefire, so integration tests requiring
Docker stay out of the fast feedback loop.
