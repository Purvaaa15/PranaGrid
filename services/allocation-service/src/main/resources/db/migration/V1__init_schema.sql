-- =============================================================================
-- PranaGrid Allocation Service — V1 Core Schema
-- =============================================================================
-- Database: pranagrid_allocation (PostgreSQL 16)
-- All timestamps are UTC (TIMESTAMPTZ). All synthetic dev data only.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- -----------------------------------------------------------------------------
-- Hospitals
-- -----------------------------------------------------------------------------
CREATE TABLE hospitals (
    id                  UUID PRIMARY KEY,
    code                VARCHAR(32) NOT NULL UNIQUE,
    name                VARCHAR(200) NOT NULL,
    city                VARCHAR(100) NOT NULL,
    state               VARCHAR(100) NOT NULL,
    region_code         VARCHAR(32) NOT NULL,
    latitude            DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude           DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    license_number      VARCHAR(100) NOT NULL UNIQUE,
    contact_email       VARCHAR(200) NOT NULL,
    transplant_capable  BOOLEAN NOT NULL DEFAULT FALSE,
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    verified_at         TIMESTAMPTZ,
    verified_by         UUID,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_hospital_status CHECK (status IN ('PENDING_VERIFICATION', 'VERIFIED', 'ACTIVE', 'SUSPENDED'))
);

CREATE INDEX idx_hospitals_status ON hospitals(status);
CREATE INDEX idx_hospitals_region ON hospitals(region_code);

-- -----------------------------------------------------------------------------
-- Application Users (RBAC + optional hospital tenant scope)
-- -----------------------------------------------------------------------------
CREATE TABLE app_users (
    id              UUID PRIMARY KEY,
    email           VARCHAR(200) NOT NULL UNIQUE,
    full_name       VARCHAR(150) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    role            VARCHAR(40) NOT NULL,
    hospital_id     UUID REFERENCES hospitals(id),
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_app_user_role CHECK (role IN (
        'SUPER_ADMIN',
        'HOSPITAL_COORDINATOR',
        'TRANSPLANT_SURGEON',
        'AMBULANCE_PARAMEDIC',
        'TRAFFIC_OPERATOR',
        'COMPLIANCE_AUDITOR'
    ))
);

-- -----------------------------------------------------------------------------
-- Recipients (synthetic patient identifiers only in dev)
-- -----------------------------------------------------------------------------
CREATE TABLE recipients (
    id                  UUID PRIMARY KEY,
    synthetic_mrn       VARCHAR(64) NOT NULL UNIQUE,
    hospital_id         UUID NOT NULL REFERENCES hospitals(id),
    organ_needed        VARCHAR(32) NOT NULL,
    blood_group         VARCHAR(8) NOT NULL,
    hla_alleles         JSONB NOT NULL DEFAULT '[]'::jsonb,
    age_years           INTEGER NOT NULL CHECK (age_years BETWEEN 0 AND 120),
    pediatric_priority  BOOLEAN NOT NULL DEFAULT FALSE,
    clinical_urgency    INTEGER NOT NULL CHECK (clinical_urgency BETWEEN 1 AND 5),
    medically_eligible  BOOLEAN NOT NULL DEFAULT TRUE,
    eligibility_notes   TEXT,
    registered_at       TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_recipient_organ CHECK (organ_needed IN ('KIDNEY', 'LIVER', 'HEART', 'LUNG', 'CORNEA', 'PANCREAS')),
    CONSTRAINT chk_recipient_blood CHECK (blood_group IN ('O-', 'O+', 'A-', 'A+', 'B-', 'B+', 'AB-', 'AB+'))
);

CREATE INDEX idx_recipients_hospital ON recipients(hospital_id);
CREATE INDEX idx_recipients_organ_blood ON recipients(organ_needed, blood_group);

-- -----------------------------------------------------------------------------
-- Donor Organs / Inventory Offers
-- -----------------------------------------------------------------------------
CREATE TABLE donor_organs (
    id                      UUID PRIMARY KEY,
    donor_code              VARCHAR(64) NOT NULL UNIQUE,
    retrieval_hospital_id   UUID NOT NULL REFERENCES hospitals(id),
    organ_type              VARCHAR(32) NOT NULL,
    blood_group             VARCHAR(8) NOT NULL,
    hla_alleles             JSONB NOT NULL DEFAULT '[]'::jsonb,
    retrieved_at            TIMESTAMPTZ NOT NULL,
    cold_ischemia_deadline  TIMESTAMPTZ,
    status                  VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE',
    synthetic_data          BOOLEAN NOT NULL DEFAULT TRUE,
    notes                   TEXT,
    created_at              TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_donor_organ CHECK (organ_type IN ('KIDNEY', 'LIVER', 'HEART', 'LUNG', 'CORNEA', 'PANCREAS')),
    CONSTRAINT chk_donor_blood CHECK (blood_group IN ('O-', 'O+', 'A-', 'A+', 'B-', 'B+', 'AB-', 'AB+')),
    CONSTRAINT chk_donor_status CHECK (status IN ('AVAILABLE', 'RESERVED_PENDING_APPROVAL', 'ALLOCATED', 'EXPIRED', 'WITHDRAWN'))
);

CREATE INDEX idx_donor_organs_status ON donor_organs(status, organ_type);

-- -----------------------------------------------------------------------------
-- Waitlist Entries
-- -----------------------------------------------------------------------------
CREATE TABLE waitlist_entries (
    id                  UUID PRIMARY KEY,
    recipient_id        UUID NOT NULL UNIQUE REFERENCES recipients(id),
    hospital_id         UUID NOT NULL REFERENCES hospitals(id),
    organ_type          VARCHAR(32) NOT NULL,
    urgency_level       INTEGER NOT NULL CHECK (urgency_level BETWEEN 1 AND 5),
    status              VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    listed_at           TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    status_reason       TEXT,
    CONSTRAINT chk_waitlist_status CHECK (status IN ('ACTIVE', 'ON_HOLD', 'MATCHED_PENDING_APPROVAL', 'ALLOCATED', 'REMOVED'))
);

CREATE INDEX idx_waitlist_active ON waitlist_entries(organ_type, status);

-- -----------------------------------------------------------------------------
-- Versioned Matching Policies (Never hardcode clinical weights in code)
-- -----------------------------------------------------------------------------
CREATE TABLE matching_policies (
    id                          UUID PRIMARY KEY,
    policy_code                 VARCHAR(64) NOT NULL,
    version                     INTEGER NOT NULL,
    organ_type                  VARCHAR(32) NOT NULL,
    clinical_validation_status  VARCHAR(64) NOT NULL,
    disclaimer                  TEXT NOT NULL,
    rules_json                  JSONB NOT NULL,
    active                      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by                  UUID,
    created_at                  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_matching_policy_code_ver UNIQUE (policy_code, version),
    CONSTRAINT chk_policy_organ CHECK (organ_type IN ('ALL', 'KIDNEY', 'LIVER', 'HEART', 'LUNG', 'CORNEA', 'PANCREAS'))
);

-- -----------------------------------------------------------------------------
-- Matching Runs (Deterministic reproduction + explainability records)
-- -----------------------------------------------------------------------------
CREATE TABLE matching_runs (
    id                  UUID PRIMARY KEY,
    donor_organ_id      UUID NOT NULL REFERENCES donor_organs(id),
    policy_id           UUID NOT NULL REFERENCES matching_policies(id),
    policy_code         VARCHAR(64) NOT NULL,
    policy_version      INTEGER NOT NULL,
    input_snapshot_hash VARCHAR(64) NOT NULL,
    input_snapshot_json JSONB NOT NULL,
    result_json         JSONB NOT NULL,
    candidate_count     INTEGER NOT NULL,
    eligible_count      INTEGER NOT NULL,
    executed_by         UUID NOT NULL,
    executed_at         TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_matching_runs_donor ON matching_runs(donor_organ_id, executed_at DESC);

-- -----------------------------------------------------------------------------
-- Allocations (Human authorization mandatory — never auto-approved)
-- -----------------------------------------------------------------------------
CREATE TABLE allocations (
    id                  UUID PRIMARY KEY,
    case_id             VARCHAR(64) NOT NULL UNIQUE,
    donor_organ_id      UUID NOT NULL REFERENCES donor_organs(id),
    recipient_id        UUID NOT NULL REFERENCES recipients(id),
    waitlist_entry_id   UUID NOT NULL REFERENCES waitlist_entries(id),
    receiving_hospital_id UUID NOT NULL REFERENCES hospitals(id),
    matching_run_id     UUID NOT NULL REFERENCES matching_runs(id),
    policy_code         VARCHAR(64) NOT NULL,
    policy_version      INTEGER NOT NULL,
    status              VARCHAR(32) NOT NULL DEFAULT 'PENDING_APPROVAL',
    proposed_by         UUID NOT NULL,
    proposed_at         TIMESTAMPTZ NOT NULL,
    decided_by          UUID,
    decided_at          TIMESTAMPTZ,
    decision_rationale  TEXT,
    explanation_json    JSONB NOT NULL,
    CONSTRAINT chk_allocation_status CHECK (status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX idx_allocations_status ON allocations(status, proposed_at DESC);

-- -----------------------------------------------------------------------------
-- Append-Only Cryptographic Hash-Chained Audit Ledger
-- -----------------------------------------------------------------------------
CREATE TABLE audit_events (
    seq_no              BIGINT PRIMARY KEY,
    event_id            UUID NOT NULL UNIQUE,
    entity_type         VARCHAR(64) NOT NULL,
    entity_id           VARCHAR(100) NOT NULL,
    operation_type      VARCHAR(64) NOT NULL,
    actor_id            VARCHAR(100) NOT NULL,
    actor_role          VARCHAR(40) NOT NULL,
    occurred_at         TIMESTAMPTZ NOT NULL,
    policy_version      VARCHAR(80),
    correlation_id      VARCHAR(64),
    canonical_payload   TEXT NOT NULL,
    payload_hash        VARCHAR(64) NOT NULL,
    prev_hash           VARCHAR(64) NOT NULL,
    curr_hash           VARCHAR(64) NOT NULL
);

CREATE INDEX idx_audit_entity ON audit_events(entity_type, entity_id);
CREATE INDEX idx_audit_occurred ON audit_events(occurred_at DESC);

-- Enforce append-only immutability at the database layer.
-- (For authorized tamper-detection demos in dev, a DBA must explicitly disable this trigger.)
CREATE OR REPLACE FUNCTION prevent_audit_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'audit_events is append-only; % is not permitted', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_events_append_only
BEFORE UPDATE OR DELETE ON audit_events
FOR EACH ROW EXECUTE FUNCTION prevent_audit_mutation();

-- Signed periodic checkpoints (Ed25519 digital signature)
CREATE TABLE audit_checkpoints (
    id                  UUID PRIMARY KEY,
    from_seq_no         BIGINT NOT NULL,
    to_seq_no           BIGINT NOT NULL,
    tip_hash            VARCHAR(64) NOT NULL,
    record_count        BIGINT NOT NULL,
    key_id              VARCHAR(80) NOT NULL,
    algorithm           VARCHAR(32) NOT NULL,
    signature_base64    TEXT NOT NULL,
    public_key_base64   TEXT NOT NULL,
    created_by          UUID NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL
);

-- -----------------------------------------------------------------------------
-- Transactional Outbox (Consumed by Redpanda relay in Phase 5)
-- -----------------------------------------------------------------------------
CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY,
    topic           VARCHAR(100) NOT NULL,
    partition_key   VARCHAR(100) NOT NULL,
    envelope_json   JSONB NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ NOT NULL,
    published_at    TIMESTAMPTZ,
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_pending ON outbox_events(status, created_at);

-- -----------------------------------------------------------------------------
-- Bulk CSV Import Jobs & Row-Level Error Reports
-- -----------------------------------------------------------------------------
CREATE TABLE import_jobs (
    id              UUID PRIMARY KEY,
    import_type     VARCHAR(32) NOT NULL,
    filename        VARCHAR(255) NOT NULL,
    status          VARCHAR(32) NOT NULL,
    total_rows      INTEGER NOT NULL,
    succeeded_rows  INTEGER NOT NULL,
    failed_rows     INTEGER NOT NULL,
    duplicate_rows  INTEGER NOT NULL,
    uploaded_by     UUID NOT NULL,
    started_at      TIMESTAMPTZ NOT NULL,
    completed_at    TIMESTAMPTZ,
    CONSTRAINT chk_import_type CHECK (import_type IN ('HOSPITALS', 'DONOR_ORGANS')),
    CONSTRAINT chk_import_status CHECK (status IN ('COMPLETED', 'PARTIAL_SUCCESS', 'FAILED'))
);

CREATE TABLE import_row_errors (
    id              UUID PRIMARY KEY,
    import_job_id   UUID NOT NULL REFERENCES import_jobs(id) ON DELETE CASCADE,
    row_number      INTEGER NOT NULL,
    error_code      VARCHAR(48) NOT NULL,
    error_message   TEXT NOT NULL,
    raw_row         TEXT NOT NULL
);

CREATE INDEX idx_import_errors_job ON import_row_errors(import_job_id, row_number);
