# PranaGrid

Decentralized, real-time organ transplant and golden-hour blood logistics coordination platform connecting hospitals, transplant coordinators, surgeons, ambulance teams, blood banks, and traffic-control authorities.

> **Important Medical & Regulatory Disclaimer:** PranaGrid is a decision-support and logistics coordination platform developed with **synthetic data**. It must never autonomously approve or override real organ allocations, replace official allocation authorities (such as NOTTO/ROTTO), or present unvalidated viability estimates or LLM outputs as medical/legal determinations.

## Architecture Overview

| Service | Phase | Stack | Responsibility |
|---|---|---|---|
| **Infrastructure** | Phase 0 | Redpanda, PostgreSQL 16 (TimescaleDB + pgvector), Redis 7.4 | Lightweight event backbone, persistence, low-latency live state |
| `allocation-service` | Phase 1 | Java 21 + Spring Boot 3 + PostgreSQL | Hospitals, recipients, waitlist, deterministic matching, SHA-256 hash-chained audit ledger |
| `telemetry-service` | Phase 2 | Go + gRPC + TimescaleDB + Redis | IoT simulator, high-throughput telemetry ingestion, condition monitoring & viability interface |
| `coordinator-agent` | Phase 3 | Python + FastAPI + LangGraph + RAG + OCR + pgvector | AI-assisted emergency coordination, citation-aware SOP retrieval, document extraction |
| `realtime-hub` | Phase 4 | Node.js + Express + TypeScript + Socket.IO + MongoDB | Authenticated WebSocket war-room hub & incident logging |
| `frontend` | Phase 4 | React + TypeScript + Redux Toolkit + Redux Saga + Tailwind | Role-based command dashboard & offline-capable Paramedic PWA |

## Hardware & Memory Budget

Designed for an 8–16 GB RAM Windows laptop. Target combined infrastructure memory: **~2.0 GB** (hard container limits):

| Component | Memory Limit | CPU Limit | Notes |
|---|---|---|---|
| Redpanda (single-node, `--smp 1 --memory 768M`) | `1024m` | `1.0` | Kafka-compatible without ZooKeeper |
| PostgreSQL 16 (`timescale/timescaledb-ha:pg16`) | `768m` | `1.0` | Logical DB per service; TimescaleDB + pgvector pre-installed |
| Redis (`redis:7.4-alpine`) | `256m` | `0.5` | `--maxmemory 192mb`, AOF persistence enabled |
| **Total Phase 0 Cap** | **2.0 GB** | **2.5** | Leaves ~0.5 GB headroom within 2.5 GB target |

## Quickstart (Phase 0 Infrastructure)

Prerequisites: **Docker Desktop** (or Podman with Compose).

```powershell
# 1. Create your local .env from template
Copy-Item .env.example .env

# 2. (Optional) Edit .env to replace placeholder passwords and avoid port conflicts
#    e.g., set POSTGRES_PORT=5433 or REDIS_PORT=6380 if native services are running.

# 3. Start infrastructure stack
.\infrastructure\scripts\infra.ps1 up

# 4. Create Redpanda topics (12 core + DLQ topics)
.\infrastructure\scripts\infra.ps1 topics

# 5. Run end-to-end infrastructure verification & capture resource usage
.\infrastructure\scripts\infra.ps1 verify
```

On Linux/macOS/WSL2 with `make`:

```bash
cp .env.example .env
make infra-up
make infra-topics
make infra-stats
```

## Documentation

- [Project Status & Progress](docs/progress/PROJECT_STATUS.md)
- [Infrastructure Guide](infrastructure/README.md)
- [Event Registry](docs/architecture/EVENT_REGISTRY.md)
- [ADR-0001: Phase 0 Infrastructure Decisions](docs/decisions/ADR-0001-phase0-infrastructure.md)
- [Event Envelope JSON Schema](contracts/events/envelope.schema.json)
