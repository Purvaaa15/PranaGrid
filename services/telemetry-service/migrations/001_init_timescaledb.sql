-- =============================================================================
-- PranaGrid Telemetry Service — TimescaleDB Initial Schema
-- =============================================================================
-- Database: pranagrid_telemetry (PostgreSQL 16 + TimescaleDB)
-- All timestamps stored in UTC (TIMESTAMPTZ). Synthetic dev data only.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS timescaledb;
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- -----------------------------------------------------------------------------
-- Transport Cases (current operational metadata & deadline tracking)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transport_cases (
    case_id                         VARCHAR(64) PRIMARY KEY,
    ambulance_id                    VARCHAR(64) NOT NULL,
    product_type                    VARCHAR(32) NOT NULL,
    status                          VARCHAR(32) NOT NULL DEFAULT 'IN_TRANSIT',
    started_at                      TIMESTAMPTZ NOT NULL,
    operational_deadline_at         TIMESTAMPTZ,
    estimated_eta_minutes           DOUBLE PRECISION NOT NULL DEFAULT 0,
    cumulative_excursion_seconds    DOUBLE PRECISION NOT NULL DEFAULT 0,
    breach_active                   BOOLEAN NOT NULL DEFAULT FALSE,
    sensor_online                   BOOLEAN NOT NULL DEFAULT TRUE,
    last_telemetry_at               TIMESTAMPTZ,
    updated_at                      TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_transport_cases_status ON transport_cases(status);

-- -----------------------------------------------------------------------------
-- Time-Series Telemetry Readings (TimescaleDB Hypertable)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS telemetry_readings (
    recorded_at     TIMESTAMPTZ NOT NULL,
    event_id        UUID NOT NULL,
    case_id         VARCHAR(64) NOT NULL,
    ambulance_id    VARCHAR(64) NOT NULL,
    product_type    VARCHAR(32) NOT NULL,
    latitude        DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude       DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    speed_kmph      DOUBLE PRECISION NOT NULL CHECK (speed_kmph BETWEEN 0 AND 250),
    temperature_c   DOUBLE PRECISION NOT NULL,
    shock_g         DOUBLE PRECISION NOT NULL CHECK (shock_g >= 0),
    humidity_pct    DOUBLE PRECISION NOT NULL CHECK (humidity_pct BETWEEN 0 AND 100),
    sensor_health   VARCHAR(32) NOT NULL,
    delayed         BOOLEAN NOT NULL DEFAULT FALSE,
    received_at     TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (recorded_at, event_id)
);

SELECT create_hypertable('telemetry_readings', 'recorded_at', if_not_exists => TRUE);

CREATE INDEX IF NOT EXISTS idx_telemetry_case_time
    ON telemetry_readings (case_id, recorded_at DESC);

-- Retain raw dev telemetry for 30 days automatically (idempotent)
SELECT add_retention_policy('telemetry_readings', INTERVAL '30 days', if_not_exists => TRUE);

-- -----------------------------------------------------------------------------
-- Condition Breaches & Operational Alerts
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS telemetry_alerts (
    id              UUID PRIMARY KEY,
    case_id         VARCHAR(64) NOT NULL,
    ambulance_id    VARCHAR(64) NOT NULL,
    alert_type      VARCHAR(40) NOT NULL,
    severity        VARCHAR(20) NOT NULL,
    message         TEXT NOT NULL,
    temperature_c   DOUBLE PRECISION,
    shock_g         DOUBLE PRECISION,
    occurred_at     TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_telemetry_alerts_case ON telemetry_alerts(case_id, occurred_at DESC);

-- -----------------------------------------------------------------------------
-- Processed Event IDs (idempotent at-least-once consumer ledger)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS processed_events (
    event_id        UUID PRIMARY KEY,
    processed_at    TIMESTAMPTZ NOT NULL
);
