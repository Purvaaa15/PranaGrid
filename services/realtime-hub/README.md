# PranaGrid — Real-Time Green-Corridor & War-Room Hub (`realtime-hub`)

Node.js + Express + TypeScript + Socket.IO + MongoDB service providing authenticated, role-scoped rooms, event deduplication, message acknowledgments, per-socket rate limiting, and persistent incident timelines.

## Rooms & Authorization
- `room:case_{caseId}` — case stakeholders (`SUPER_ADMIN`, `COMPLIANCE_AUDITOR`, authorized coordinators/surgeons/paramedics/traffic)
- `room:hospital_{hospitalId}` — hospital-scoped coordinators/surgeons
- `room:ambulance_{ambulanceId}` — assigned paramedic, coordinators, traffic operators
- `room:traffic_{regionId}` — region-scoped traffic operators

## Run & Test
```powershell
Set-Location D:\PranaGrid\services\realtime-hub
npm.cmd install
npm.cmd test
npm.cmd run build

# Start locally (uses native MongoDB on 127.0.0.1:27017)
Get-Content D:\PranaGrid\.env | ForEach-Object { if ($_ -match '^([^#][^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process') } }
npm.cmd start
```
Health: http://localhost:8084/healthz | Metrics: http://localhost:8084/metrics
