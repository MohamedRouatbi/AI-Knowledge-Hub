# AI Knowledge Hub

Enterprise platform for centralising, searching and reasoning over internal
company knowledge using LLMs and Retrieval-Augmented Generation.

> **Status: Phase 2 core complete.** Authentication, the gateway, and document
> storage with versioning and text extraction all work end to end. 47 tests
> pass, including 23 integration tests against real PostgreSQL and real MinIO
> via Testcontainers. Kafka events are the next commit.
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

### Running the P1 services

```bash
mvn -pl auth-service spring-boot:run       # :8081
mvn -pl gateway-service spring-boot:run    # :8080
```

Then, through the gateway:

```bash
# Register an organization; its first user becomes the OWNER
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"organizationName":"Acme Corporation","organizationSlug":"acme",
       "email":"ada@acme.test","password":"correct-horse-battery",
       "displayName":"Ada Lovelace"}'

# Use the returned accessToken
curl http://localhost:8080/api/v1/auth/me -H "Authorization: Bearer $ACCESS_TOKEN"
```

Passwords have a 12-character floor, and the organization slug must be
lowercase alphanumeric with hyphens.

### Documents

```bash
mvn -pl document-service spring-boot:run    # :8082, needs MinIO running
```

```bash
# Upload (multipart). Roles OWNER/ADMIN/MEMBER may write; VIEWER is read-only.
curl -X POST http://localhost:8080/api/v1/documents \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -F 'file=@handbook.pdf' -F 'title=Employee Handbook'

# Uploading again appends a version; it never overwrites
curl -X POST http://localhost:8080/api/v1/documents/$ID/versions \
  -H "Authorization: Bearer $ACCESS_TOKEN" -F 'file=@handbook-v2.pdf'

# Any earlier version stays downloadable
curl -OJ "http://localhost:8080/api/v1/documents/$ID/content?version=1" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

PDF, DOCX, PPTX, XLSX, HTML and Markdown all extract through one Tika parser.
A file whose text cannot be extracted is still stored — the version is simply
marked `extraction_status: FAILED`, since the bytes are what matter most.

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
| **P1** | `auth-service` (JWT, RBAC, tenants) + `gateway-service` | ✅ Done |
| **P2** | `document-service` — MinIO, Tika, versioning, lifecycle | ✅ Core done |
| **P2b** | Kafka `document.uploaded` events | Next |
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

| Module | Port | Purpose |
|---|---|---|
| [shared-library](shared-library/) | — | Error model (RFC 9457), `TenantContext`, internal headers, auto-configuration |
| [auth-service](auth-service/) | 8081 | Tenants, users, RBAC, token issuance, JWKS |
| [gateway-service](gateway-service/) | 8080 | Single ingress: routing, JWT validation, identity propagation, rate limiting |
| [document-service](document-service/) | 8082 | Upload, versioning, lifecycle, MinIO storage, Tika text extraction |
| [infrastructure](infrastructure/) | — | Compose data plane, Postgres init |
| [docs/adr](docs/adr/) | — | Architecture decision records |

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
Docker stay out of the fast feedback loop. They are marked
`@Testcontainers(disabledWithoutDocker = true)`, so they skip rather than fail
on a machine with no Docker running — check for `Skipped` in the output if you
expect them to have run.

Two tests are worth knowing about, because they guard invariants rather than
behaviour:

- `InternalHeaderStripFilterTest` — proves a client cannot spoof
  `X-Hub-Tenant-Id`. The entire trust model of every downstream service rests
  on this ([ADR 0002](docs/adr/0002-identity-propagation.md)).
- `AuthFlowIT.refreshRotatesAndDetectsReplay` — proves a replayed refresh token
  revokes the whole session, *and stays revoked*
  ([ADR 0005](docs/adr/0005-token-strategy.md)).
- `DocumentFlowIT` — four tests assert one tenant cannot read, download, list
  or delete another's documents. Isolation is enforced purely in application
  code ([ADR 0002](docs/adr/0002-identity-propagation.md)), so a single query
  missing its `tenant_id` predicate is a data leak with nothing else to catch
  it.

Working with Spring Boot 4 for the first time? Read
[ADR 0004](docs/adr/0004-spring-boot-4-dependency-landscape.md) first — it
records the renames and relocations whose failure mode is silence rather than
an error.
