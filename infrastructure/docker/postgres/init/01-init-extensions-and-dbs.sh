#!/usr/bin/env bash
# =============================================================================
# PranaGrid PostgreSQL Initialization Script
# =============================================================================
# Creates isolated per-service logical databases and least-privilege roles:
#   - pranagrid_allocation  (Java allocation-service; relational + pgcrypto)
#   - pranagrid_telemetry   (Go telemetry-service; TimescaleDB hypertables)
#   - pranagrid_coordinator (Python coordinator-agent; pgvector embeddings)
#
# Runs automatically once on first container boot when PGDATA is empty.
# Safe to re-run manually (idempotent checks).
# =============================================================================

set -euo pipefail

psql_exec() {
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER}" --dbname "$1"
}

create_role_and_db() {
  local db_name="$1"
  local db_user="$2"
  local db_password="$3"

  echo "[init] Ensuring role '${db_user}' and database '${db_name}'..."

  psql -v ON_ERROR_STOP=1 \
    --username "${POSTGRES_USER}" \
    --dbname "postgres" \
    -v role_name="${db_user}" \
    -v role_pass="${db_password}" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'role_name', :'role_pass')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'role_name')
\gexec
SQL

  psql -v ON_ERROR_STOP=1 \
    --username "${POSTGRES_USER}" \
    --dbname "postgres" \
    -v db_name="${db_name}" \
    -v role_name="${db_user}" <<'SQL'
SELECT format('CREATE DATABASE %I OWNER %I', :'db_name', :'role_name')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db_name')
\gexec
SQL

  # Enforce strict database-level isolation between microservices
  psql -v ON_ERROR_STOP=1 \
    --username "${POSTGRES_USER}" \
    --dbname "postgres" \
    -v db_name="${db_name}" \
    -v role_name="${db_user}" <<'SQL'
REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;
GRANT CONNECT, TEMPORARY, CREATE ON DATABASE :"db_name" TO :"role_name";
SQL

  psql -v ON_ERROR_STOP=1 \
    --username "${POSTGRES_USER}" \
    --dbname "${db_name}" \
    -v role_name="${db_user}" <<'SQL'
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT ALL ON SCHEMA public TO :"role_name";
SQL
}

# 1. Allocation Service DB (relational + cryptographic helpers)
create_role_and_db \
  "${ALLOCATION_DB_NAME}" \
  "${ALLOCATION_DB_USER}" \
  "${ALLOCATION_DB_PASSWORD}"

psql_exec "${ALLOCATION_DB_NAME}" <<'SQL'
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
SQL

# 2. Telemetry Service DB (TimescaleDB for time-series ingestion)
create_role_and_db \
  "${TELEMETRY_DB_NAME}" \
  "${TELEMETRY_DB_USER}" \
  "${TELEMETRY_DB_PASSWORD}"

psql_exec "${TELEMETRY_DB_NAME}" <<'SQL'
CREATE EXTENSION IF NOT EXISTS timescaledb;
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
SQL

# 3. Coordinator Agent DB (pgvector for citation-aware RAG compliance retrieval)
create_role_and_db \
  "${COORDINATOR_DB_NAME}" \
  "${COORDINATOR_DB_USER}" \
  "${COORDINATOR_DB_PASSWORD}"

psql_exec "${COORDINATOR_DB_NAME}" <<'SQL'
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
SQL

echo "[init] PranaGrid databases, roles, and extensions initialized successfully."
