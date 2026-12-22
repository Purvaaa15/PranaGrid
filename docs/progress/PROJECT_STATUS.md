# PranaGrid — Project Status & Progress Tracker

**Last Updated:** 2026-12-22
**Current Phase:** Phase 6 — Kubernetes (`k3d`), Observability & Hardening (**ALL 7 PHASES BUILT** — `k3d` & Prometheus/Grafana runtime optional/unverified until `k3d` installed)

## Environment Assessment (Verified 2026-12-19)

| Component | Status | Version / Details |
|---|---|---|
| OS | Verified | Windows 11 (`NT 10.0.26300.0`, amd64) |
| CPU | Verified | 12 logical processors (`Intel64 Family 6 Model 186 Stepping 3`) |
| RAM | Verified | 15.65 GB total, ~4.01 GB available at inspection (74% load) |
| Git | Found | `2.46.0.windows.1` |
| Java | Partial | Oracle JDK `23.0.1` and `25.0.2 LTS` installed (`JAVA_HOME` unset; **JDK 21 not installed**) |
| Maven | Found | Apache Maven `3.9.14` (verified with explicit `JAVA_HOME=C:\Program Files\Java\jdk-23`) |
| Python | Found | `3.10.11` (`C:\Users\purva\AppData\Local\Programs\Python\Python310\python.exe`), `pip` found |
| Node.js / npm | Found | Node `v24.14.0`, `npm.cmd` `11.9.0` (`npm.ps1` blocked by PS ExecutionPolicy) |
| PostgreSQL (native) | Found | `psql` `18.4` (**no TimescaleDB or pgvector extensions installed**) |
| Redis (native) | Found | Binaries in `C:\Program Files\Redis\` (sandbox blocked execution with DLL relocation error) |
| MongoDB (native) | Found | `mongod` `v8.2.7` |
| **Docker / Compose** | **Verified** | Installed and running (`pranagrid-redpanda`, `pranagrid-postgres`, `pranagrid-redis` all `healthy`) |
| **Go** | **Verified** | `go version go1.27.5 windows/amd64` (`C:\Program Files\Go\bin\go.exe`) |
| **k3d / kubectl** | **MISSING** | Required for Phase 6 (Kubernetes deployment) |
| **make** | **MISSING** | Workaround provided via `infrastructure/scripts/infra.ps1` |
| WSL2 | Restricted | `wsl.exe` exists; `wsl --status` denied in sandbox |

## Phase 0 Task Checklist

### Completed (Artifacts Created & Statically Validated)
- [x] Inspect workspace (`d:\PranaGrid` was empty) and host environment
- [x] Initialize Git repository
- [x] Create `.gitignore` and `.gitattributes` (enforcing LF for `.sh`/`.sql`/`.yml`)
- [x] Create `.env.example` (configurable ports, zero real secrets, resource caps)
- [x] Create `README.md` and `Makefile`
- [x] Create `infrastructure/docker/docker-compose.yml` (Redpanda, PostgreSQL 16 `timescaledb-ha`, Redis 7.4; 2.0 GB hard cap; loopback ports; healthchecks; persistent volumes)
- [x] Create `infrastructure/docker/postgres/init/01-init-extensions-and-dbs.sh` (isolated per-service DBs, least-privilege roles, `timescaledb`, `vector`, `pgcrypto`)
- [x] Create `infrastructure/scripts/create-topics.ps1` and `create-topics.sh` (16 core topics + 5 DLQs)
- [x] Create `infrastructure/scripts/infra.ps1` and `verify-infra.ps1`
- [x] Create `infrastructure/README.md`
- [x] Create `contracts/events/envelope.schema.json`
- [x] Create `docs/architecture/EVENT_REGISTRY.md`
- [x] Create `docs/decisions/ADR-0001-phase0-infrastructure.md`

### Completed & Verified (Phase 0 Exit Criteria Met)
- [x] Install Docker Desktop (WSL2 backend) on host
- [x] Copy `.env.example` to `.env` and remap host ports (`POSTGRES_PORT=5433`, `REDIS_PORT=6380`)
- [x] Run `.\infrastructure\scripts\infra.ps1 up` — all 3 containers reached `healthy`
- [x] Run `.\infrastructure\scripts\infra.ps1 topics` — all 21 topics (16 core + 5 DLQ) created
- [x] Run `.\infrastructure\scripts\infra.ps1 verify` — all 5/5 checks PASSED including Redpanda produce/consume roundtrip
- [x] Verify volume persistence across `infra.ps1 down` + `infra.ps1 up` — all 21 topics persisted

## Measured Resource Usage (2026-12-20, verified post-fix idle baseline)

| Container | CPU % | Mem Usage | Mem Limit | Mem % |
|---|---|---|---|---|
| `pranagrid-redpanda` | `7.77%` | `203.5 MiB` | `1 GiB` | `19.87%` |
| `pranagrid-postgres` | `0.08%` | `56.76 MiB` | `768 MiB` | `7.39%` |
| `pranagrid-redis` | `1.16%` | `6.621 MiB` | `256 MiB` | `2.59%` |
| **Total** | — | **~266.88 MiB (~0.26 GB)** | **2.0 GiB** | **13.03%** |

## Tests Passed / Failed / Unverified

- **Passed (Live Verified 2026-12-20):**
  - `docker compose config --quiet` exited `0`.
  - All 3 containers (`pranagrid-redpanda`, `pranagrid-postgres`, `pranagrid-redis`) started and reported `healthy` (`127.0.0.1:5433->5432`, `127.0.0.1:6380->6379`, Redpanda `9644/18081/18082/19092`).
  - All 21 Redpanda topics created (`16` core + `5` `.dlq`, `PARTITIONS=1`, `REPLICAS=1`).
  - Redpanda cluster health (`Healthy: true`) and probe topic produce/consume roundtrip (`probe-0388ec7061384694a409ba6a605650fa`).
  - PostgreSQL extensions confirmed: `pranagrid_allocation` (`pgcrypto,plpgsql,uuid-ossp`), `pranagrid_telemetry` (`pgcrypto,plpgsql,timescaledb`), `pranagrid_coordinator` (`pgcrypto,plpgsql,vector`).
  - PostgreSQL least-privilege DB isolation confirmed (all 3 cross-DB connect attempts denied).
  - Redis authenticated `PING` + `SET`/`GET`/`DEL` roundtrip verified.
  - Persistence verified: `infra.ps1 down` + `infra.ps1 up` restored all 3 containers `healthy` in ~6s with all 21 topics intact.
  - Combined idle memory usage **~267 MiB**, well under the 2.0–2.5 GB budget.
- **Passed (Static Checks):**
  - PowerShell AST syntax parse passed for `infra.ps1`, `verify-infra.ps1`, and `create-topics.ps1`.
  - JSON Schema (`contracts/events/envelope.schema.json`) parsed via Python 3.10.
  - LF line endings verified on `01-init-extensions-and-dbs.sh`, `create-topics.sh`, `docker-compose.yml`, and `Makefile`.
- **Failed:** None.
- **Unverified:** None for Phase 0.

## Phase 1 Task Checklist (`services/allocation-service/`)

### Completed & Verified (2026-12-20)
- [x] Spring Boot 3.4.5 + Maven project (`--release 21` bytecode target, compiles on JDK 23) + multi-stage `Dockerfile`
- [x] Flyway migrations (`V1__init_schema.sql`, `V2__seed_demo_matching_policy.sql`) applied cleanly on PostgreSQL 16 (`localhost:5433/pranagrid_allocation`)
- [x] Hibernate `ddl-auto: validate` passed
- [x] Versioned REST APIs (`/api/v1`) with OpenAPI/Swagger UI (`/swagger-ui.html`) and structured JSON logging + correlation IDs
- [x] Stateless JWT authentication + RBAC (`SUPER_ADMIN`, `HOSPITAL_COORDINATOR`, `TRANSPLANT_SURGEON`, `COMPLIANCE_AUDITOR`, etc.) + hospital-level tenant scoping
- [x] Hospital registration, verification, activation, suspension
- [x] Recipient, donor organ, and waitlist management
- [x] Policy-versioned deterministic matching engine (`DEV_DEMO_POLICY:v1` flagged `UNVALIDATED_SYNTHETIC_DEMO`), explanation breakdown, bit-for-bit reproduction API, and fairness summary
- [x] Human-authorized allocation workflow (always starts `PENDING_APPROVAL`; coordinator blocked with `403`; surgeon approval required)
- [x] Append-only SHA-256 hash-chained audit ledger (`pg_advisory_xact_lock`, DB append-only trigger, `PAYLOAD_HASH_MISMATCH` / `SEQUENCE_GAP` / `PREV_HASH_MISMATCH` detection) + Ed25519 signed checkpoints
- [x] Transactional outbox table (`outbox_events`) writing standard PranaGrid Event Envelope JSON (ready for Phase 5 Redpanda relay)
- [x] CSV bulk import (Apache Commons CSV, UTF-8 BOM stripping, duplicate detection, `PARTIAL_SUCCESS`, row-level error reports, job history)
- [x] Unit test suite: **12/12 passed** (`AuditServiceTest`, `AuditSignerTest`, `BulkImportServiceTest`, `MatchingEngineTest`, `JwtServiceTest`)
- [x] Live end-to-end smoke test (`scripts/smoke-test.ps1`): **12/12 checks passed** including live PostgreSQL tamper detection & restoration

## Phase 2 Task Checklist (`services/telemetry-service/`)

### Completed & Verified (2026-12-20)
- [x] Authoritative gRPC contract at `contracts/protobuf/telemetry.proto` (mirrored at `services/telemetry-service/proto/telemetry.proto`)
- [x] Go 1.27.5 module (`go.mod` / `go.sum`) + multi-stage `Dockerfile`
- [x] TimescaleDB schema (`migrations/001_init_timescaledb.sql`) with `telemetry_readings` hypertable, 30-day retention policy, `transport_cases`, `telemetry_alerts`, and idempotent `processed_events`
- [x] Strict telemetry validator (rejects malformed JSON, invalid UUIDs, out-of-range coordinates/temp/speed/humidity, unsupported product types; flags delayed events)
- [x] Product-specific condition monitoring & viability interface (`UNVALIDATED_SYNTHETIC_DEMO`) separating clinical viability status, storage-condition compliance, transport ETA, and remaining operational deadline + uncertainty
- [x] Redis live-state caching (`latest`, `viability`, `status`, and `live` hash with TTL)
- [x] Redpanda consumer (`telemetry.raw`, manual offset commit) + producer (`telemetry.updated`, `telemetry.breach`, `viability.warning`, `sensor.offline`, `telemetry.raw.dlq`)
- [x] Background `OfflineMonitor` emitting `sensor.offline` once per outage
- [x] gRPC server (`:50051`, `GetLiveViability`, `GetLatestTelemetry`, `GetTransportStatus`, `StreamTelemetry` using `pranagrid-json` codec) + `cmd/grpc-probe`
- [x] HTTP health/metrics/debug server (`:8082`: `/healthz`, `/readyz`, `/metrics`, `/api/v1/cases/{caseId}/status`)
- [x] Standalone multi-ambulance 1 Hz IoT simulator (`cmd/simulator`: normal kidney, heart breach+shock, blood RBC sensor dropout)
- [x] Go unit tests: **all passed** (`validator`, `viability`, `processor`)
- [x] Live Phase 2 smoke test (`scripts/smoke-test.ps1`): **ALL PASSED** (19 readings persisted, 6 breaches, 3 sensor-offline alerts, Redis verified, all 4 gRPC RPCs verified live)
- [x] VS Code step-by-step run guide (`docs/guides/RUN_IN_VSCODE.md`)

## Phase 3 Task Checklist (`services/coordinator-agent/`)

### Completed & Verified (2026-12-20)
- [x] Python 3.10 + FastAPI + Uvicorn + Pydantic v2 isolated `.venv` + `Dockerfile`
- [x] pgvector schema (`migrations/001_init_pgvector.sql`) applied cleanly on `pranagrid_coordinator` (`guideline_documents`, `guideline_chunks` `vector(384)`, `hospital_readiness`, `coordinator_workflows`, `workflow_checkpoints`, `document_verifications`, `document_access_logs`, `coordinator_events_outbox`, `processed_events`)
- [x] Citation-aware RAG compliance engine (`rag/`) with deterministic 384-dim `HashEmbeddingProvider` (zero PyTorch/GPU download; pluggable for cloud embeddings), PDF text extraction (`pypdf`), and clearly labeled `SYNTHETIC_DEMO_SOP` seed docs
- [x] Tesseract OCR document verification pipeline (`ocr/verifier.py`) wired to `C:\Program Files\Tesseract-OCR\tesseract.exe`, conflict/anomaly flagging, access logs, and mandatory human-review disclaimer
- [x] Explicit LangGraph `StateGraph` emergency coordinator (`agents/workflow.py`) with PostgreSQL step checkpoints, idempotency by `event_id`, freshness-aware hospital readiness evaluation, Haversine ETA feasibility, emergency coordination packet, and mandatory `AWAITING_HUMAN_APPROVAL` gate
- [x] Pluggable rationale generator (`app/llm.py`) — Gemini REST API when `GEMINI_API_KEY` set, deterministic template fallback otherwise
- [x] Optional Redpanda background worker (`app/broker.py`) for `telemetry.breach`, `viability.warning`, `hospital.icu_unavailable` + outbox relay
- [x] `pytest -v`: **6/6 passed** (`test_ocr.py`, `test_rag.py`, `test_workflow.py`)
- [x] Live smoke test (`scripts/smoke_test.py`): **ALL PASSED in 5.3s** (pgvector RAG, real Tesseract OCR, LangGraph workflow, 9 checkpoints, idempotent replay, coordinator `403` / surgeon `APPROVED`)

## Phase 4 Task Checklist (`services/realtime-hub/` & `frontend/`)

### Completed & Verified (2026-12-20)
- [x] `services/realtime-hub/`: Node.js + Express + TypeScript + Socket.IO + MongoDB + `kafkajs` optional bridge
- [x] JWT handshake authentication, strict role-based room authorization (`room:case_*`, `room:hospital_*`, `room:ambulance_*`, `room:traffic_*`), event deduplication, message acknowledgments, per-socket sliding-window rate limiting
- [x] `npm.cmd test`: **3/3 passed** (room auth, dedup, live Socket.IO auth/ack/dedup/broadcast) + `tsc` build clean
- [x] Live native MongoDB **8.2.7** persistence + unique-index deduplication verified (`{ ok1: true, ok2: false, count: 1 }`)
- [x] `frontend/`: React + Vite + TypeScript + Redux Toolkit + Redux Saga + Tailwind CSS + Leaflet + Recharts + Paramedic PWA (`manifest.webmanifest` + shell-only `sw.js`)
- [x] All 6 role views implemented (`DashboardPage`, `WarRoomPage` with interactive Leaflet map & chat, `AllocationPage` with policy breakdown & approval gate, `ReadinessPage` with freshness/expiration badges, `AuditVerifierPage` with tamper-demo, `ParamedicPwaPage` with offline queue & GPS consent toggle, `RerouteModal` with SOP citations)
- [x] `frontend` production build (`tsc && vite build`): **0 errors** (`dist/assets/index-DikuSrdH.js`, `233.21 kB` gzipped)

## Phase 5 Task Checklist (End-to-End Redpanda Integration)

### Completed & Verified (2026-12-20)
- [x] Java `allocation-service`: added `kafka-clients`, transactional `OutboxRelay` (`ALLOCATION_KAFKA_ENABLED=true`), and CORS config
- [x] Go `telemetry-service`: added `organ.allocated` consumer (auto-initializes `transport_cases`) and CORS headers
- [x] Python `coordinator-agent`: added FastAPI `CORSMiddleware` and verified Redpanda consumer + outbox relay
- [x] Redpanda `docker-compose.yml` fix: advertised `external://127.0.0.1:19092` (resolves Windows IPv6 stall in `kafka-python-ng`)
- [x] Full 17-step live E2E test (`scripts/e2e-integration-test.ps1` + `scripts/e2e-ws-listener.js`): **ALL 17 PASSED** (`CASE-6E71BC96`, 14 live Socket.IO events across 9 event types, MongoDB 14 events, audit chain valid across 39 events, `organ.allocated -> Go`: **1,332 ms**, `telemetry.breach -> coordinator`: **1,571 ms**, intentional duplicate dropped!)
- [x] E2E report written at `docs/testing/E2E_INTEGRATION_REPORT.md`

## Phase 6 Task Checklist (Kubernetes, Observability & Hardening)

### Completed (Artifacts Created & Statically Validated 2026-12-22)
- [x] Observability overlay: `infrastructure/docker/docker-compose.observability.yml` (Prometheus `256m` + Grafana `256m`)
- [x] Prometheus scrape config (`prometheus/prometheus.yml`) targeting Redpanda, `telemetry-service`, `coordinator-agent`, `realtime-hub`, and `allocation-service`
- [x] Grafana auto-provisioned datasource + `pranagrid-overview.json` dashboard
- [x] Frontend multi-stage Nginx container (`frontend/Dockerfile` + `frontend/nginx.conf`)
- [x] Lightweight `k3d` cluster config & Kubernetes manifests (`infrastructure/k3d/00..50*.yaml` + `01-secrets.example.yaml` + `README.md`)
- [x] Final architecture & security docs: `docs/architecture/SYSTEM_ARCHITECTURE.md` and `docs/security/HARDENING_CHECKLIST.md`

### Optional Runtime Verification (Not Executed — `k3d` Not Installed)
- [ ] Install `k3d` (`winget install -e --id k3d.k3d`), build/import local images, apply manifests, test pod restart recovery
- [ ] Start Prometheus + Grafana overlay and verify live scraped dashboards

## Known Issues & Risks

1. **Native PostgreSQL 18 / Redis on host:** Occupied ports `5432` and `6379`; mitigated cleanly in `.env` (`POSTGRES_PORT=5433`, `REDIS_PORT=6380`).
2. **Stale hospital readiness in Phase 5 E2E run:** Properly excluded by expiration rules (refresh readiness via `PUT /api/v1/hospitals/readiness` when running live demos).
3. **`k3d` CLI not installed:** `kubectl` is present via Docker Desktop; `k3d` manifests are ready to apply once `k3d` is installed.
4. **Frontend live Socket.IO auto-binding & bundle splitting:** Future polish items documented in `SYSTEM_ARCHITECTURE.md`.
5. **Non-clinical demo data & ephemeral Ed25519 keys:** Tracked in `docs/security/HARDENING_CHECKLIST.md`.

## Roadmap Status Summary
- **Phase 0 (Foundation & Docker Stack):** COMPLETE & LIVE-VERIFIED (`~267 MiB` idle)
- **Phase 1 (`allocation-service` Java/Spring Boot):** COMPLETE & LIVE-VERIFIED (`12/12` unit + `12/12` live + tamper detection)
- **Phase 2 (`telemetry-service` Go/gRPC/TimescaleDB/Redis):** COMPLETE & LIVE-VERIFIED (unit + live gRPC + Redpanda)
- **Phase 3 (`coordinator-agent` Python/FastAPI/LangGraph/pgvector/OCR):** COMPLETE & LIVE-VERIFIED (`6/6` pytest + live smoke test)
- **Phase 4 (`realtime-hub` Node/Socket.IO/MongoDB + `frontend` React/Redux/PWA):** COMPLETE & LIVE-VERIFIED (`3/3` hub tests + MongoDB + Vite build)
- **Phase 5 (End-to-End Redpanda Integration):** COMPLETE & LIVE-VERIFIED (all 17 steps passed across all 4 services + Socket.IO + MongoDB + audit chain)
- **Phase 6 (k3d, Observability, Hardening & Capstone Docs):** ARTIFACTS & DOCS COMPLETE (runtime `k3d`/Grafana optional)
