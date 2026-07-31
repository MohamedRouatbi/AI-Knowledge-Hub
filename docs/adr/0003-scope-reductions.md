# ADR 0003 — Deliberate scope reductions from the original spec

- **Status:** Accepted
- **Date:** 2026-07-31

## Context

The original specification lists seven services, an Angular SPA, Kubernetes +
Helm, Kafka, a full observability stack, OCR, speech-to-text, a workflow engine
and three SaaS integrations. It also contains redundancy: two AI frameworks,
two search engines, two reverse proxies.

The target machine has 15.7 GB RAM, a 2 GB MX330 GPU, and (before the Docker
data-root move) 10.1 GB free on `C:`.

## Decisions

### Elasticsearch — dropped

Hybrid search uses **pgvector** (cosine similarity) fused with **Postgres
`tsvector`** full-text search via Reciprocal Rank Fusion. The spec itself said
"pgvector **or** Elasticsearch". This removes a ~2 GB container and a second
datastore to operate, back up and keep consistent, while still delivering
genuine hybrid retrieval.

### Spring AI over LangChain4j

Both were listed. Running both would be duplicated plumbing, not an additional
capability. Spring AI integrates with Boot's auto-configuration and testing
model, which is the rest of this stack.

### No Python embedding service

The spec listed HuggingFace Transformers and Sentence Transformers. Spring AI
ships an ONNX-based embedding model that runs in-JVM on CPU, removing an entire
Python service, its container and its cross-process hop.

### One reverse proxy, not two

NGINX for local Compose, Kubernetes Ingress in-cluster. Traefik is dropped.

### Deferred, not cancelled

OCR (scanned PDFs), speech-to-text, the Jira/Slack/Teams integrations and the
voice/multi-modal features move to post-P7. The spec already lists most of them
under "Future Enhancements".

## Consequence

The AI provider decision is explicitly **still open**. All AI code targets
Spring AI's `ChatModel` / `EmbeddingModel` interfaces so that choosing Ollama,
Mistral, OpenAI or Anthropic later is a dependency and profile change rather
than a rewrite. This is revisited at P3.
