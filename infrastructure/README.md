# PranaGrid Infrastructure Guide (Phase 0)

This directory contains the lightweight local Docker Compose environment and helper scripts for PranaGrid Phase 0.

## Components & Ports

All published ports bind strictly to `127.0.0.1` (loopback only) to avoid exposing local development databases or brokers to the LAN.

| Service | Container Name | Image (env-overridable) | Host Port (default) | Internal Address | Memory Limit | CPU Limit |
|---|---|---|---|---|---|---|
| Redpanda (Kafka API) | `pranagrid-redpanda` | `docker.redpanda.com/redpandadata/redpanda:v26.2.6` | `19092` | `redpanda:9092` | `1024m` | `1.0` |
| Redpanda Schema Registry | `pranagrid-redpanda` | same | `18081` | `redpanda:8081` | — | — |
| Redpanda HTTP Proxy | `pranagrid-redpanda` | same | `18082` | `redpanda:8082` | — | — |
| Redpanda Admin API | `pranagrid-redpanda` | same | `9644` | `redpanda:9644` | — | — |
| PostgreSQL 16 (TimescaleDB + pgvector) | `pranagrid-postgres` | `timescale/timescaledb-ha:pg16` | `5432` | `postgres:5432` | `768m` | `1.0` |
| Redis 7.4 | `pranagrid-redis` | `redis:7.4-alpine` | `6379` | `redis:6379` | `256m` | `0.5` |

**Combined hard container cap:** `2048m` (**2.0 GB**), within the 2–2.5 GB local laptop budget.

## Persistent Volumes

| Volume Name | Container Mount Path | Purpose |
|---|---|---|
| `pranagrid-redpanda-data` | `/var/lib/redpanda/data` | Redpanda topics, offsets, and cluster state |
| `pranagrid-postgres-data` | `/home/postgres/pgdata/data` | PostgreSQL 16 cluster (NOTE: `-ha` image uses `/home/postgres/pgdata/data`, NOT `/var/lib/postgresql/data`) |
| `pranagrid-redis-data` | `/data` | Redis AOF (`appendonly yes`) and RDB snapshots |

## Per-Service Logical Databases

On first boot, `docker/postgres/init/01-init-extensions-and-dbs.sh` provisions three isolated databases and least-privilege roles:

| Database | Role | Extensions Enabled | Owning Service |
|---|---|---|---|
| `pranagrid_allocation` | `allocation_user` | `pgcrypto`, `uuid-ossp` | `allocation-service` (Phase 1) |
| `pranagrid_telemetry` | `telemetry_user` | `timescaledb`, `pgcrypto` | `telemetry-service` (Phase 2) |
| `pranagrid_coordinator` | `coordinator_user` | `vector` (pgvector), `pgcrypto` | `coordinator-agent` (Phase 3) |

`PUBLIC` connect privileges are revoked on all three databases to enforce strict database-per-service isolation even inside a shared single-node PostgreSQL instance.

## Windows Setup & Troubleshooting

### 1. Docker Desktop Installation
If `docker` is not installed, install Docker Desktop with the WSL2 backend:
```powershell
winget install -e --id Docker.DockerDesktop
```
Reboot if prompted, launch Docker Desktop, and verify `docker version` and `docker compose version`.

### 2. Bound WSL2 Memory on 16 GB Laptops
To prevent WSL2's `vmmem` process from consuming excessive host RAM, configure `%USERPROFILE%\.wslconfig`:
```ini
[wsl2]
memory=4GB
processors=4
swap=2GB
```
Then restart WSL with `wsl --shutdown`.

### 3. Avoiding Port Conflicts with Native Windows Services
If native PostgreSQL (e.g., PostgreSQL 18) or Redis is already running on this machine, override the host ports in `.env` before running `infra.ps1 up`:
```env
POSTGRES_PORT=5433
REDIS_PORT=6380
```

### 4. Re-running Init Scripts
PostgreSQL only runs `/docker-entrypoint-initdb.d/*` when `PGDATA` is empty. To re-initialize from scratch (destructive):
```powershell
.\infrastructure\scripts\infra.ps1 reset
.\infrastructure\scripts\infra.ps1 up
```
