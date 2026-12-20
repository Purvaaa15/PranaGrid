# Running PranaGrid in VS Code (Phases 0, 1 & 2)

Step-by-step instructions to open, configure, and run every component built so far using **VS Code** on Windows 11.

---

## Recommended VS Code Extensions

Install these in VS Code (`Ctrl+Shift+X`):
- **Extension Pack for Java** (`vscjava.vscode-java-pack`)
- **Spring Boot Extension Pack** (`vmware.vscode-boot-dev-pack`)
- **Go** (`golang.go`)
- **Docker** (`ms-azuretools.vscode-docker`)
- **REST Client** (`humao.rest-client`) or Thunder Client / Postman

---

## Step 1 — Open the Monorepo in VS Code

```powershell
code D:\PranaGrid
```
Open a terminal inside VS Code: **`Terminal → New Terminal`** (PowerShell).

---

## Step 2 — Phase 0: Start Infrastructure (Docker Desktop)

1. Make sure **Docker Desktop** is open and shows **Engine running**.
2. In VS Code Terminal #1, run:
```powershell
Set-Location D:\PranaGrid
powershell -ExecutionPolicy Bypass -File .\infrastructure\scripts\infra.ps1 up
powershell -ExecutionPolicy Bypass -File .\infrastructure\scripts\infra.ps1 verify
```
Wait for `All Phase 0 infrastructure checks PASSED.` (ports: PostgreSQL `5433`, Redis `6380`, Redpanda `19092`).

*(You only need to run `infra.ps1 topics` once; topics persist inside the Docker volume.)*

---

## Step 3 — Phase 1: Run `allocation-service` (Java / Spring Boot 3)

Open **VS Code Terminal #2** (`+` icon in the Terminal panel):

```powershell
Set-Location D:\PranaGrid\services\allocation-service

# Load DB password & JWT secret from root .env without printing them
Get-Content D:\PranaGrid\.env | ForEach-Object {
    if ($_ -match '^([^#][^=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}

$env:JAVA_HOME = 'C:\Program Files\Java\jdk-23'

# Optional: supply dev passwords to seed RBAC accounts on first run
$env:DEV_ADMIN_PASSWORD = 'DevAdminPass123!'
$env:DEV_COORDINATOR_PASSWORD = 'DevCoordPass123!'
$env:DEV_SURGEON_PASSWORD = 'DevSurgeonPass123!'
$env:DEV_AUDITOR_PASSWORD = 'DevAuditorPass123!'

mvn.cmd spring-boot:run
```

Verify in your browser:
- **Swagger UI:** http://localhost:8081/swagger-ui.html
- **Health:** http://localhost:8081/actuator/health

Run Phase 1 automated checks:
```powershell
# Unit tests (12/12)
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-23'
Set-Location D:\PranaGrid\services\allocation-service
mvn.cmd -B -o test

# Live end-to-end smoke test (12/12) — uses port 18089 so it won't conflict with 8081
powershell -ExecutionPolicy Bypass -File D:\PranaGrid\services\allocation-service\scripts\smoke-test.ps1
```

---

## Step 4 — Phase 2: Run `telemetry-service` (Go + gRPC + TimescaleDB + Redis)

Open **VS Code Terminal #3**:

```powershell
Set-Location D:\PranaGrid\services\telemetry-service

Get-Content D:\PranaGrid\.env | ForEach-Object {
    if ($_ -match '^([^#][^=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}

$env:KAFKA_BROKERS = 'localhost:19092'
& 'C:\Program Files\Go\bin\go.exe' run ./cmd/telemetry-service
```

Check health & metrics in your browser:
- **Health:** http://localhost:8082/healthz
- **Prometheus Metrics:** http://localhost:8082/metrics
- **Case Status (after simulator runs):** http://localhost:8082/api/v1/cases/SIM-CASE-BREACH-02/status

---

## Step 5 — Phase 2: Run the Multi-Ambulance IoT Simulator

Open **VS Code Terminal #4**:

```powershell
Set-Location D:\PranaGrid\services\telemetry-service
& 'C:\Program Files\Go\bin\go.exe' run ./cmd/simulator -brokers localhost:19092 -ticks 15
```
*(Pass `-ticks 0` to stream continuously every second until `Ctrl+C`.)*

Query all **4 live gRPC RPCs** on `:50051` from Terminal #4:
```powershell
& 'C:\Program Files\Go\bin\go.exe' run ./cmd/grpc-probe -addr 127.0.0.1:50051 -case SIM-CASE-BREACH-02
```

Run Phase 2 automated checks:
```powershell
Set-Location D:\PranaGrid\services\telemetry-service
& 'C:\Program Files\Go\bin\go.exe' test -v ./...
powershell -ExecutionPolicy Bypass -File .\scripts\smoke-test.ps1
```

---

## Step 6 — Phase 3: Run `coordinator-agent` (Python + FastAPI + LangGraph + pgvector + OCR)

Open **VS Code Terminal #5**:

```powershell
Set-Location D:\PranaGrid\services\coordinator-agent

Get-Content D:\PranaGrid\.env | ForEach-Object {
    if ($_ -match '^([^#][^=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}

.\.venv\Scripts\uvicorn.exe app.main:app --host 127.0.0.1 --port 8083 --reload
```

Verify in your browser:
- **Swagger UI:** http://localhost:8083/docs
- **Health:** http://localhost:8083/healthz
- **Metrics:** http://localhost:8083/metrics

Run Phase 3 automated checks:
```powershell
Set-Location D:\PranaGrid\services\coordinator-agent
.\.venv\Scripts\pytest.exe -v
.\.venv\Scripts\python.exe scripts\smoke_test.py
```

---

## Step 7 — Phase 4: Run `realtime-hub` (Node.js Socket.IO) & `frontend` (React PWA)

Open **VS Code Terminal #6** (`realtime-hub`, port `8084`, uses native MongoDB `127.0.0.1:27017`):
```powershell
Set-Location D:\PranaGrid\services\realtime-hub
Get-Content D:\PranaGrid\.env | ForEach-Object {
    if ($_ -match '^([^#][^=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}
npm.cmd start
```
Verify: http://localhost:8084/healthz | http://localhost:8084/metrics

Open **VS Code Terminal #7** (`frontend`, port `5173`):
```powershell
Set-Location D:\PranaGrid\frontend
npm.cmd run dev
```
Open: **http://127.0.0.1:5173**

---

## Step 8 — Inspect Live Data (Optional)

- **Redpanda topics:**
  ```powershell
  docker exec pranagrid-redpanda rpk topic list
  docker exec pranagrid-redpanda rpk topic consume telemetry.breach --num 1 --offset start
  ```
- **PostgreSQL / TimescaleDB:**
  ```powershell
  docker exec -it pranagrid-postgres psql -U pranagrid_admin -d pranagrid_telemetry -c "SELECT case_id, temperature_c, shock_g, recorded_at FROM telemetry_readings ORDER BY recorded_at DESC LIMIT 10;"
  ```
- **Redis live state:**
  ```powershell
  docker exec pranagrid-redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli HGETALL pranagrid:telemetry:live:SIM-CASE-BREACH-02'
  ```

---

## Step 7 — Stopping Everything Cleanly

1. Press `Ctrl+C` in Terminals #2, #3, and #4.
2. Stop Docker containers (volumes & data are preserved):
   ```powershell
   Set-Location D:\PranaGrid
   powershell -ExecutionPolicy Bypass -File .\infrastructure\scripts\infra.ps1 down
   ```
