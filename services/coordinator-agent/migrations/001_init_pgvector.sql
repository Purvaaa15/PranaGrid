-- =============================================================================
-- PranaGrid Coordinator Agent — pgvector Initial Schema
-- =============================================================================
-- Database: pranagrid_coordinator (PostgreSQL 16 + pgvector)
-- Embedding dimension: 384 (lightweight local hashed embeddings; upgradeable).
-- All timestamps stored in UTC (TIMESTAMPTZ).
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- -----------------------------------------------------------------------------
-- Guideline / SOP Documents (versioned compliance corpus)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS guideline_documents (
    id                  UUID PRIMARY KEY,
    doc_code            VARCHAR(64) NOT NULL,
    version             INTEGER NOT NULL,
    source_title        VARCHAR(255) NOT NULL,
    issuing_authority   VARCHAR(120) NOT NULL,
    authority_status    VARCHAR(48) NOT NULL,
    organ_scope         VARCHAR(32) NOT NULL DEFAULT 'ALL',
    filename            VARCHAR(255),
    content_hash        VARCHAR(64) NOT NULL,
    active              BOOLEAN NOT NULL DEFAULT TRUE,
    ingested_at         TIMESTAMPTZ NOT NULL,
    UNIQUE (doc_code, version)
);

CREATE TABLE IF NOT EXISTS guideline_chunks (
    id              UUID PRIMARY KEY,
    document_id     UUID NOT NULL REFERENCES guideline_documents(id) ON DELETE CASCADE,
    doc_code        VARCHAR(64) NOT NULL,
    version         INTEGER NOT NULL,
    chunk_index     INTEGER NOT NULL,
    organ_scope     VARCHAR(32) NOT NULL DEFAULT 'ALL',
    content         TEXT NOT NULL,
    embedding       vector(384) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX IF NOT EXISTS idx_guideline_chunks_organ ON guideline_chunks(organ_scope);

-- -----------------------------------------------------------------------------
-- Hospital Readiness (timestamped with expiration to prevent stale decisions)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS hospital_readiness (
    hospital_id         VARCHAR(64) PRIMARY KEY,
    hospital_name       VARCHAR(200) NOT NULL,
    city                VARCHAR(100) NOT NULL,
    region_code         VARCHAR(32) NOT NULL,
    latitude            DOUBLE PRECISION NOT NULL,
    longitude           DOUBLE PRECISION NOT NULL,
    icu_beds_available  INTEGER NOT NULL CHECK (icu_beds_available >= 0),
    or_available        BOOLEAN NOT NULL,
    surgeon_available   BOOLEAN NOT NULL,
    transplant_team_ready BOOLEAN NOT NULL,
    blood_bank_ready    BOOLEAN NOT NULL DEFAULT TRUE,
    operational_status  VARCHAR(32) NOT NULL,
    confirmed_at        TIMESTAMPTZ NOT NULL,
    expires_at          TIMESTAMPTZ NOT NULL
);

-- -----------------------------------------------------------------------------
-- Coordinator Workflows & Checkpoints (LangGraph state persistence)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS coordinator_workflows (
    workflow_id             UUID PRIMARY KEY,
    event_id                UUID NOT NULL UNIQUE,
    case_id                 VARCHAR(64) NOT NULL,
    incident_type           VARCHAR(64) NOT NULL,
    correlation_id          VARCHAR(64) NOT NULL,
    status                  VARCHAR(40) NOT NULL,
    current_hospital_id     VARCHAR(64),
    recommended_hospital_id VARCHAR(64),
    packet_json             JSONB NOT NULL,
    state_json              JSONB NOT NULL,
    approval_actor          VARCHAR(120),
    approval_rationale      TEXT,
    decided_at              TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_workflows_case ON coordinator_workflows(case_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_workflows_status ON coordinator_workflows(status);

CREATE TABLE IF NOT EXISTS workflow_checkpoints (
    id              UUID PRIMARY KEY,
    workflow_id     UUID NOT NULL REFERENCES coordinator_workflows(workflow_id) ON DELETE CASCADE,
    step_name       VARCHAR(64) NOT NULL,
    step_order      INTEGER NOT NULL,
    state_snapshot  JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_checkpoints_wf ON workflow_checkpoints(workflow_id, step_order);

-- -----------------------------------------------------------------------------
-- OCR Document Verifications & Access Audit Logs
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS document_verifications (
    id                  UUID PRIMARY KEY,
    case_id             VARCHAR(64),
    document_type       VARCHAR(64) NOT NULL,
    filename            VARCHAR(255) NOT NULL,
    content_hash        VARCHAR(64) NOT NULL,
    verification_status VARCHAR(64) NOT NULL,
    extracted_json      JSONB NOT NULL,
    anomalies_json      JSONB NOT NULL,
    disclaimer          TEXT NOT NULL,
    uploaded_by         VARCHAR(120) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS document_access_logs (
    id              UUID PRIMARY KEY,
    document_id     UUID NOT NULL REFERENCES document_verifications(id) ON DELETE CASCADE,
    actor           VARCHAR(120) NOT NULL,
    action          VARCHAR(48) NOT NULL,
    accessed_at     TIMESTAMPTZ NOT NULL
);

-- -----------------------------------------------------------------------------
-- Outgoing Events & Processed Event IDs (idempotent consumer + audit trail)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS coordinator_events_outbox (
    id              UUID PRIMARY KEY,
    topic           VARCHAR(100) NOT NULL,
    partition_key   VARCHAR(100) NOT NULL,
    envelope_json   JSONB NOT NULL,
    published       BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS processed_events (
    event_id        UUID PRIMARY KEY,
    processed_at    TIMESTAMPTZ NOT NULL
);
