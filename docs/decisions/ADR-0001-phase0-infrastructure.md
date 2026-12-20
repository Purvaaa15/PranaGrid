# ADR-0001: Phase 0 Local Infrastructure Stack & Resource Budget

- **Status:** Accepted
- **Date:** 2026-12-19
- **Context:** PranaGrid must run reliably on a standard 8–16 GB RAM Windows laptop with a target combined local infrastructure footprint of ~2.0–2.5 GB. The inspected host has **15.65 GB RAM total (~4.01 GB free at inspection)** and 12 logical CPU cores.

## Decisions

### 1. Redpanda instead of Apache Kafka + ZooKeeper
- **Choice:** Single-node `docker.redpanda.com/redpandadata/redpanda:v26.2.6` with `--mode=dev-container --smp=1 --memory=768M --reserve-memory=0M` and container limit `1024m`.
- **Trade-off:** Eliminates JVM heap overhead and ZooKeeper container(s). Single-node sacrifices fault tolerance locally (replication factor 1), which is acceptable for development while preserving full Kafka wire compatibility.

### 2. Single-node PostgreSQL 16 (`timescale/timescaledb-ha:pg16`) with Logical DB Isolation
- **Choice:** One PostgreSQL container (`mem_limit: 768m`, `shared_buffers=128MB`, `max_connections=50`) hosting three isolated logical databases (`pranagrid_allocation`, `pranagrid_telemetry`, `pranagrid_coordinator`) with dedicated least-privilege roles and `PUBLIC` connect revoked.
- **Extensions:** `pgcrypto`/`uuid-ossp` on allocation DB, `timescaledb` on telemetry DB, `vector` (pgvector) on coordinator DB.
- **Trade-off:** Running 3 separate Postgres containers would waste ~600+ MB on duplicate shared buffers and background workers. Logical DB isolation enforces service boundaries while keeping memory low.
- **Operational Note:** `timescale/timescaledb-ha` stores data at `/home/postgres/pgdata/data` (not `/var/lib/postgresql/data`).

### 3. Redis 7.4 Alpine
- **Choice:** `redis:7.4-alpine` with `--requirepass`, `--appendonly yes`, `--maxmemory 192mb`, `--maxmemory-policy allkeys-lru`, container limit `256m`.
- **Trade-off:** `allkeys-lru` prevents OOM crashes under high telemetry load; critical durable state always lives in PostgreSQL/TimescaleDB, not Redis.

### 4. Defer MongoDB, Prometheus, Grafana & k3d to Their Owning Phases
- **Choice:** Do not run MongoDB, Prometheus, or Grafana in Phase 0.
- **Reason:** MongoDB 8.2.7 is already installed natively on the host and isn't needed until Phase 4 (`realtime-hub`). Observability and k3d belong in Phase 6.

### 5. Loopback Port Binding & Configurable Ports
- **Choice:** Bind all published container ports to `127.0.0.1` and expose `POSTGRES_PORT`/`REDIS_PORT` via `.env`.
- **Reason:** Native PostgreSQL 18 and Redis binaries exist on the Windows host; configurable ports prevent collisions without modifying Compose YAML.

### 6. Dual Scripts (`Makefile` + `infrastructure/scripts/infra.ps1`)
- **Choice:** Provide PowerShell scripts alongside `Makefile`.
- **Reason:** GNU `make` is not installed on the target Windows host.

## Consequences

- Combined Phase 0 hard memory cap is **2.0 GB** (`1024m + 768m + 256m`), leaving ~0.5 GB headroom within the 2.5 GB target.
- Verified idle runtime memory footprint (2026-12-20): **~267 MiB** (`203.5 MiB` Redpanda, `56.76 MiB` PostgreSQL, `6.621 MiB` Redis), with all 21 topics persisting across `down` / `up` recreation.
