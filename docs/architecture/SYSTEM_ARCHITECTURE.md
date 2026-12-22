# PranaGrid — Master System Architecture

## 1. Vision & Scope
PranaGrid is a polyglot, event-driven healthcare logistics coordination platform for organ transplant and golden-hour blood product transport. It connects hospitals, coordinators, surgeons, paramedics, traffic operators, and compliance auditors while enforcing **deterministic explainable matching**, **human authorization for critical medical actions**, and **tamper-evident cryptographic auditing**.

## 2. High-Level Architecture

```mermaid
flowchart LR
    UI["React + Redux Saga PWA<br/>(frontend :5173 / :80)"]
    HUB["Realtime Hub<br/>(Node.js + Socket.IO :8084)"]
    ALLOC["Allocation Service<br/>(Java 21 + Spring Boot :8081)"]
    TELEM["Telemetry Service<br/>(Go + gRPC :50051 / :8082)"]
    COORD["Coordinator Agent<br/>(Python + FastAPI + LangGraph :8083)"]
    SIM["IoT Ambulance Simulator<br/>(Go 1 Hz CLI)"]
    RP[("Redpanda<br/>(:19092)")]
    PG[("PostgreSQL 16<br/>(TimescaleDB + pgvector :5433)")]
    REDIS[("Redis 7.4<br/>(:6380)")]
    MONGO[("MongoDB 8.2<br/>(:27017)")]
    PROM["Prometheus (:9090)<br/>+ Grafana (:3000)"]

    UI <-->|"WebSocket (JWT)"| HUB
    UI -->|"REST / Health"| ALLOC
    UI -->|"REST / Health"| TELEM
    UI -->|"REST / Health"| COORD

    ALLOC -->|"outbox relay"| RP
    SIM -->|"telemetry.raw"| RP
    RP -->|"organ.allocated / telemetry.raw"| TELEM
    TELEM -->|"updated / breach / warning / offline"| RP
    RP -->|"breach / warning / icu_unavail"| COORD
    COORD -->|"reroute / compliance"| RP
    RP -->|"all operational events"| HUB

    ALLOC --- PG
    TELEM --- PG
    TELEM --- REDIS
    COORD --- PG
    HUB --- MONGO
    COORD -.->|"HTTP status"| TELEM
    PROM -.->|"scrape /metrics"| TELEM
    PROM -.->|"scrape /metrics"| COORD
    PROM -.->|"scrape /metrics"| HUB
    PROM -.->|"scrape /public_metrics"| RP
```

## 3. Event Flow (Verified 17-Step E2E Scenario)

```mermaid
sequenceDiagram
    participant Surg as Surgeon / API
    participant Java as Allocation Service
    participant RP as Redpanda
    participant Go as Telemetry Service
    participant Py as Coordinator Agent
    participant Node as Realtime Hub (Socket.IO)

    Surg->>Java: Approve Allocation (human gate)
    Java->>RP: organ.allocated (via OutboxRelay)
    RP->>Go: organ.allocated (auto-init transport_case)
    Go->>RP: telemetry.breach (12.4°C HEART)
    RP->>Py: telemetry.breach
    Py->>Py: LangGraph (readiness + pgvector SOPs)
    Py->>RP: reroute.proposed (AWAITING_HUMAN_APPROVAL)
    RP->>Node: broadcast to room:case_{caseId}
    Surg->>Py: Approve Reroute (human gate)
    Py->>RP: reroute.approved + emergency.workflow_completed
    RP->>Node: live broadcast + MongoDB timeline
```

## 4. Service & Data Ownership Matrix

| Service | Primary Store | Isolated DB / Collection | Key APIs |
|---|---|---|---|
| `allocation-service` | PostgreSQL 16 | `pranagrid_allocation` (`allocation_user`) | REST `/api/v1/*`, Swagger `/swagger-ui.html` |
| `telemetry-service` | TimescaleDB + Redis | `pranagrid_telemetry` (`telemetry_user`) + Redis hashes | gRPC `:50051`, HTTP `/healthz`, `/metrics` |
| `coordinator-agent` | PostgreSQL + pgvector | `pranagrid_coordinator` (`coordinator_user`) | REST `/api/v1/*`, Swagger `/docs` |
| `realtime-hub` | MongoDB 8.2 | `pranagrid_realtime.incident_logs` | Socket.IO + REST `/api/v1/cases/:id/incidents` |
| `frontend` | Browser state (shell-only SW) | Redux Toolkit + Saga | SPA / Paramedic PWA |

## 5. Known Limitations & Future Enhancements
1. **Non-clinical demo policies:** Seeded matching policy (`DEV_DEMO_POLICY:v1`), viability profiles, and SOPs (`SYNTHETIC_DEMO_SOP`) are strictly placeholders; replace with official authorized NOTTO/ROTTO protocols before any real pilot.
2. **gRPC wire codec:** Uses `pranagrid-json` over HTTP/2 locally because `protoc` is not installed; canonical `.proto` lives at `contracts/protobuf/telemetry.proto`.
3. **Ephemeral Ed25519 key & local embeddings:** Configure KMS-managed Ed25519 keys and cloud embeddings (`GEMINI_API_KEY`) for production deployments.
4. **No live municipal traffic-signal control:** Map routes and ETAs are simulated for development.
5. **Browser live Socket.IO binding:** Frontend probes live service health and provides interactive simulation views; full browser JWT login + live Socket.IO binding is ready to wire directly against `:8081`–`:8084`.
6. **Code-splitting:** Split Leaflet/Recharts routes with `React.lazy()` to reduce the `796 kB` (`233 kB` gzipped) frontend bundle.
