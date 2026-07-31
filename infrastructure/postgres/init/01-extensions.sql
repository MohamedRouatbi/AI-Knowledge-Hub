-- Runs once, on first initialisation of an empty data volume.
-- If you change this file you must recreate the volume for it to re-run:
--   docker compose -f infrastructure/docker-compose.dev.yml down -v

-- Vector similarity search for the RAG pipeline (Phase 3).
CREATE EXTENSION IF NOT EXISTS vector;

-- Trigram indexes: used by hybrid search (Phase 4) for fuzzy keyword matching
-- alongside tsvector full-text search.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- gen_random_uuid() for primary keys.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- One schema per service. Services share a Postgres instance in development
-- but never read each other's tables: each service owns its schema, which
-- keeps the door open to splitting them onto separate instances later.
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS documents;
CREATE SCHEMA IF NOT EXISTS ai;
CREATE SCHEMA IF NOT EXISTS analytics;
CREATE SCHEMA IF NOT EXISTS notifications;
