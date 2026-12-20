# PranaGrid — Allocation & Cryptographic Audit Service (`allocation-service`)

Authoritative standalone microservice for hospital registration, recipient & donor organ management, waitlist management, policy-versioned deterministic matching, human-authorized allocation approval, SHA-256 hash-chained audit ledger with Ed25519 checkpoints, and CSV bulk imports.

> **Important:** The seeded policy `DEV_DEMO_POLICY:v1` is strictly marked `UNVALIDATED_SYNTHETIC_DEMO` for local testing. It must never be used for real clinical organ allocation.

## Stack
- Java 21 bytecode target (compiles cleanly on JDK 21 or JDK 23)
- Spring Boot 3.4.5, Spring Data JPA, Spring Security (JWT + RBAC), Flyway
- PostgreSQL 16 (`pranagrid_allocation` on `localhost:5433` via Phase 0 Docker stack)
- OpenAPI / Swagger UI (`/swagger-ui.html`)

## Environment Variables

Load from repo `.env` (or export in PowerShell before running):
- `POSTGRES_HOST` (default `localhost`)
- `POSTGRES_PORT` (default `5433`)
- `ALLOCATION_DB_NAME` (default `pranagrid_allocation`)
- `ALLOCATION_DB_USER` (default `allocation_user`)
- `ALLOCATION_DB_PASSWORD` (**required**)
- `JWT_SECRET` (**required**, ≥ 32 bytes)
- `JWT_ISSUER` (default `pranagrid-local`)
- `DEV_ADMIN_PASSWORD`, `DEV_COORDINATOR_PASSWORD`, `DEV_SURGEON_PASSWORD`, `DEV_AUDITOR_PASSWORD` (optional; seeds local RBAC dev accounts on startup when set)

## Run Tests (Standalone, No DB Needed)
```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-23'
Set-Location D:\PranaGrid\services\allocation-service
mvn.cmd test
```

## Run Service Locally
```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-23'
$env:ALLOCATION_DB_PASSWORD='<from D:\PranaGrid\.env>'
$env:JWT_SECRET='<from D:\PranaGrid\.env>'
$env:DEV_ADMIN_PASSWORD='DevAdminPass123!'
$env:DEV_SURGEON_PASSWORD='DevSurgeonPass123!'
$env:DEV_COORDINATOR_PASSWORD='DevCoordPass123!'
$env:DEV_AUDITOR_PASSWORD='DevAuditorPass123!'
Set-Location D:\PranaGrid\services\allocation-service
mvn.cmd spring-boot:run
```

Swagger UI: `http://localhost:8081/swagger-ui.html`
Health: `http://localhost:8081/actuator/health`

## Key REST Endpoints (`/api/v1`)
- `POST /auth/login`, `POST /auth/users`, `GET /auth/me`
- `POST /hospitals`, `GET /hospitals`, `GET /hospitals/{id}`, `POST /hospitals/{id}/verify|activate|suspend`
- `POST /recipients`, `GET /recipients`, `GET /recipients/{id}`, `PATCH /recipients/{id}/eligibility`
- `POST /donor-organs`, `GET /donor-organs`, `GET /donor-organs/{id}`
- `POST /waitlist`, `GET /waitlist`, `PATCH /waitlist/{id}`
- `POST /matching/run`, `GET /matching/runs/{runId}/reproduce`, `GET /matching/fairness-summary`, `GET|POST /matching/policies`
- `POST /allocations`, `POST /allocations/{id}/approve`, `POST /allocations/{id}/reject`, `GET /allocations`
- `GET /audit/events`, `GET /audit/events/{entityType}/{entityId}`, `GET /audit/verify`, `POST|GET /audit/checkpoints`, `GET /audit/checkpoints/{id}/verify`
- `POST /imports/hospitals`, `POST /imports/donor-organs`, `GET /imports/jobs`, `GET /imports/jobs/{jobId}`

## Demonstrating Tamper Detection Against PostgreSQL
`audit_events` has a database-level append-only trigger (`trg_audit_events_append_only`). To simulate a rogue DBA tampering with record #2 in a dev database:
```sql
ALTER TABLE audit_events DISABLE TRIGGER trg_audit_events_append_only;
UPDATE audit_events SET canonical_payload = '{"tampered":true}' WHERE seq_no = 2;
ALTER TABLE audit_events ENABLE TRIGGER trg_audit_events_append_only;
```
Calling `GET /api/v1/audit/verify` immediately returns `"valid": false` with `"failureType": "PAYLOAD_HASH_MISMATCH"`.
