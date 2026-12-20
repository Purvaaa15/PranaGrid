# PranaGrid — Golden-Hour Telemetry & Viability Service (`telemetry-service`)

Go service for high-throughput IoT ambulance telemetry ingestion, TimescaleDB time-series storage, Redis live state, storage-condition compliance monitoring, gRPC APIs, and a standalone multi-ambulance 1 Hz simulator.

> **Medical Safety Note:** All storage envelopes and operational window estimates are flagged `UNVALIDATED_SYNTHETIC_DEMO`. This service explicitly separates **clinical viability status**, **storage-condition compliance**, **transport ETA**, and **operational deadline remaining** — displaying uncertainty and model limitations.

## Ports & Interfaces
- **gRPC Server:** `:50051` (`pranagrid.telemetry.v1.TelemetryService` — `GetLiveViability`, `GetLatestTelemetry`, `GetTransportStatus`, `StreamTelemetry`)
  - Canonical `.proto`: [`contracts/protobuf/telemetry.proto`](../../contracts/protobuf/telemetry.proto)
  - Local dev codec: `pranagrid-json` (enables gRPC HTTP/2 transport without requiring `protoc` on Windows).
- **HTTP Health / Metrics:** `:8082` (`/healthz`, `/readyz`, `/metrics`, `/api/v1/cases/{caseId}/status`)
- **Redpanda Topics:** consumes `telemetry.raw`; produces `telemetry.updated`, `telemetry.breach`, `viability.warning`, `sensor.offline`, `telemetry.raw.dlq`.

## Run Unit Tests
```powershell
Set-Location D:\PranaGrid\services\telemetry-service
& 'C:\Program Files\Go\bin\go.exe' test -v ./...
```

## Run Service + Simulator Locally
Terminal 1 (telemetry-service):
```powershell
Set-Location D:\PranaGrid\services\telemetry-service
$env:TELEMETRY_DB_PASSWORD='<from D:\PranaGrid\.env>'
$env:REDIS_PASSWORD='<from D:\PranaGrid\.env>'
& 'C:\Program Files\Go\bin\go.exe' run ./cmd/telemetry-service
```

Terminal 2 (multi-ambulance 1 Hz IoT simulator):
```powershell
Set-Location D:\PranaGrid\services\telemetry-service
& 'C:\Program Files\Go\bin\go.exe' run ./cmd/simulator -brokers localhost:19092 -ticks 12
```
Default scenarios:
- `SIM-CASE-NORMAL-01` (`KIDNEY`, compliant ~4°C)
- `SIM-CASE-BREACH-02` (`HEART`, temperature breach `11.4°C` at tick 3 + shock spike `6.2g` at tick 5)
- `SIM-CASE-BLOOD-03` (`BLOOD_PACKED_RBC`, sensor dropout from tick 4 to 25 → triggers `sensor.offline`)
