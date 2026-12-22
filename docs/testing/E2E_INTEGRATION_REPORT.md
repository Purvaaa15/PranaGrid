# PranaGrid Phase 5 — End-to-End Integration Report

**Date:** 2026-12-20
**Script:** [`scripts/e2e-integration-test.ps1`](../../scripts/e2e-integration-test.ps1) + [`scripts/e2e-ws-listener.js`](../../scripts/e2e-ws-listener.js)
**Test Case:** `CASE-6E71BC96`
**Shared Correlation ID:** `d937c224-390a-49a3-8659-feb7f39dcda1`
**Environment:** Windows 11 laptop, Docker Desktop (Redpanda v26.2.6, PostgreSQL 16 + TimescaleDB + pgvector, Redis 7.4), native MongoDB 8.2.7, local JAR/binary/uvicorn/node processes.

## Verified 17-Step Workflow Results

| Stage | Result | Measured / Observed |
|---|---|---|
| Service startup (all 4 backends wired to Redpanda) | **PASS** | `allocation-service` (`:28081`), `telemetry-service` (`:28082`/`50052`), `coordinator-agent` (`:28083`), `realtime-hub` (`:28084`) all healthy |
| Steps 1–2: Register hospital/recipient/waitlist/donor, deterministic match, propose allocation | **PASS** | `CASE-6E71BC96` created in `PENDING_APPROVAL` |
| Steps 3–4: Authorized surgeon approves allocation → Java `OutboxRelay` publishes `organ.allocated` | **PASS** | Outbox row flushed to Redpanda |
| Step 5: Go `telemetry-service` consumes `organ.allocated` & auto-initializes `transport_cases` | **PASS** | **1,332 ms** end-to-end (including 500 ms outbox poll interval) |
| Steps 6–7: Raw telemetry breach (`12.4°C` HEART) + intentional duplicate replay | **PASS** | `ingested_total=1`, `breaches_total=1`, `duplicates_total=90` (historical replay + intentional dup dropped), `rejected_total=0` |
| Steps 8–12: Go emits `telemetry.breach` → Python consumes → LangGraph finishes at `AWAITING_HUMAN_APPROVAL` | **PASS** | **1,571 ms** end-to-end (workflow `792baa35-ab78-4777-ab04-012bae1be2ef`) |
| Steps 13 & 16: Live Socket.IO `room:case_CASE-6E71BC96` delivery | **PASS** | **14 events** delivered live covering **9 event types**: `allocation.approval_required`, `compliance.verified`, `emergency.workflow_completed`, `organ.allocated`, `reroute.approved`, `reroute.proposed`, `telemetry.breach`, `telemetry.updated`, `viability.warning` |
| Steps 14–15: Human approval of reroute | **PASS** | Approved by `TRANSPLANT_SURGEON`; `reroute.approved` + `emergency.workflow_completed` emitted |
| Step 17: Audit hash chain integrity (`GET /api/v1/audit/verify`) | **PASS** | `valid: true` across **39 events** |
| MongoDB incident timeline persistence | **PASS** | **14 events** persisted for `CASE-6E71BC96` |

## Real Bugs Found & Fixed During Integration
1. **E2E port collision (`18081`):** Redpanda Schema Registry binds `127.0.0.1:18081`; moved E2E test ports to `28081–28084` (`50052`).
2. **Windows IPv6 broker advertise timeout (`kafka-python-ng`):** Redpanda advertised `external://localhost:19092`, causing Python to stall on IPv6 `::1`. Fixed root cause in `infrastructure/docker/docker-compose.yml` to advertise `external://127.0.0.1:19092` (and `pandaproxy` to `127.0.0.1:18082`).

## Known Observations & Limitations
- **`recommended_hospital_id` was empty in this run:** Seeded demo hospitals from Phase 3 (`60`-min TTL) had naturally expired by the time Phase 5 ran, so the coordinator **correctly refused** to recommend stale capacity. Re-confirming readiness via `PUT /api/v1/hospitals/readiness` restores recommendations.
- **No frontend live-WebSocket auto-binding yet:** React UI includes **Check Backends** live health probing and demo state; full live JWT + Socket.IO binding in browser UI is a documented follow-up enhancement.
- **Single-node local latencies:** Measurements reflect a single Windows laptop under synthetic load and are NOT production SLAs.
