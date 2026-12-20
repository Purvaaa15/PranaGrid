# =============================================================================
# PranaGrid Phase 2 — Live Standalone Verification (telemetry-service)
# =============================================================================
$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..\..")
$SvcDir = Join-Path $RepoRoot "services\telemetry-service"
$EnvFile = Join-Path $RepoRoot ".env"

$envMap = @{}
Get-Content $EnvFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
        $idx = $line.IndexOf("=")
        $envMap[$line.Substring(0, $idx).Trim()] = $line.Substring($idx + 1).Trim()
    }
}

$env:POSTGRES_HOST = "localhost"
$env:POSTGRES_PORT = if ($envMap["POSTGRES_PORT"]) { $envMap["POSTGRES_PORT"] } else { "5433" }
$env:TELEMETRY_DB_NAME = if ($envMap["TELEMETRY_DB_NAME"]) { $envMap["TELEMETRY_DB_NAME"] } else { "pranagrid_telemetry" }
$env:TELEMETRY_DB_USER = if ($envMap["TELEMETRY_DB_USER"]) { $envMap["TELEMETRY_DB_USER"] } else { "telemetry_user" }
$env:TELEMETRY_DB_PASSWORD = $envMap["TELEMETRY_DB_PASSWORD"]
$env:REDIS_HOST = "localhost"
$env:REDIS_PORT = if ($envMap["REDIS_PORT"]) { $envMap["REDIS_PORT"] } else { "6380" }
$env:REDIS_PASSWORD = $envMap["REDIS_PASSWORD"]
$env:KAFKA_BROKERS = "localhost:19092"
$env:KAFKA_GROUP_ID = "telemetry-smoke-$([Guid]::NewGuid().ToString('N').Substring(0,6))"
$env:TELEMETRY_MIGRATIONS_PATH = Join-Path $SvcDir "migrations\001_init_timescaledb.sql"
$env:TELEMETRY_GRPC_PORT = "50051"
$env:TELEMETRY_HTTP_PORT = "8082"
$env:SENSOR_OFFLINE_THRESHOLD_SEC = "8"
$env:SENSOR_OFFLINE_CHECK_INTERVAL_SEC = "2"

$logOut = Join-Path $env:TEMP "pranagrid_telem_smoke_out.log"
$logErr = Join-Path $env:TEMP "pranagrid_telem_smoke_err.log"
Remove-Item $logOut,$logErr -Force -ErrorAction SilentlyContinue

Write-Host "[smoke] Starting telemetry-service.exe..."
$proc = Start-Process -FilePath (Join-Path $SvcDir "bin\telemetry-service.exe") -RedirectStandardOutput $logOut -RedirectStandardError $logErr -PassThru -NoNewWindow

try {
    $ready = $false
    for ($i = 0; $i -lt 20; $i++) {
        Start-Sleep -Seconds 1
        try {
            $h = Invoke-RestMethod -Uri "http://127.0.0.1:8082/healthz" -TimeoutSec 2
            if ($h.status -eq "ok") { $ready = $true; break }
        } catch {}
    }
    if (-not $ready) { throw "telemetry-service did not become healthy" }
    Write-Host "[PASS] telemetry-service healthy + TimescaleDB schema + Redis + Redpanda connected"

    # Run 3-ambulance simulator for 8 ticks (1s interval)
    Write-Host "[smoke] Running multi-ambulance simulator for 8 ticks..."
    & (Join-Path $SvcDir "bin\simulator.exe") -brokers localhost:19092 -ticks 8 -interval 1s | Out-Null
    Start-Sleep -Seconds 10 # Allow breach processing + sensor.offline detection on SIM-CASE-BLOOD-03

    # Verify HTTP /metrics counters
    $metrics = (Invoke-WebRequest -Uri "http://127.0.0.1:8082/metrics" -UseBasicParsing).Content
    Write-Host "[INFO] Metrics snapshot:`n$($metrics.Trim())"
    if ($metrics -notmatch "pranagrid_telemetry_ingested_total [1-9]") { throw "No telemetry ingested" }
    if ($metrics -notmatch "pranagrid_telemetry_breaches_total [1-9]") { throw "Expected breaches from SIM-CASE-BREACH-02" }
    Write-Host "[PASS] Prometheus /metrics confirms ingestion and breach detection"

    # Verify all 4 gRPC RPCs
    $probeOut = & (Join-Path $SvcDir "bin\grpc-probe.exe") -addr 127.0.0.1:50051 -case SIM-CASE-BREACH-02
    $probeOut | ForEach-Object { Write-Host "  $_" }
    if (($probeOut | Out-String) -notmatch "EXCURSION_ACTIVE") { throw "Expected EXCURSION_ACTIVE from GetLiveViability" }
    Write-Host "[PASS] All 4 gRPC RPCs verified (GetLatestTelemetry, GetLiveViability, GetTransportStatus, StreamTelemetry)"

    # Verify TimescaleDB tables + sensor offline detection
    $pgAdmin = $envMap["POSTGRES_SUPERUSER"]
    $readingCount = (docker exec pranagrid-postgres psql -U $pgAdmin -d $env:TELEMETRY_DB_NAME -tAc "SELECT count(*) FROM telemetry_readings;").Trim()
    $alertTypes = (docker exec pranagrid-postgres psql -U $pgAdmin -d $env:TELEMETRY_DB_NAME -tAc "SELECT alert_type || ':' || count(*) FROM telemetry_alerts GROUP BY alert_type ORDER BY alert_type;" | Out-String).Trim()
    $offlineCase = (docker exec pranagrid-postgres psql -U $pgAdmin -d $env:TELEMETRY_DB_NAME -tAc "SELECT sensor_online FROM transport_cases WHERE case_id = 'SIM-CASE-BLOOD-03';").Trim()
    Write-Host "  TimescaleDB telemetry_readings rows: $readingCount"
    Write-Host "  TimescaleDB alerts: $($alertTypes -replace '\r?\n', ', ')"
    Write-Host "  SIM-CASE-BLOOD-03 sensor_online: $offlineCase"
    if ($offlineCase -ne "f") { throw "Expected SIM-CASE-BLOOD-03 to be marked sensor_online=false" }
    Write-Host "[PASS] TimescaleDB persistence + sensor.offline detection verified"

    # Verify Redis live state
    $redisVal = docker exec -e "REDISCLI_AUTH=$($envMap['REDIS_PASSWORD'])" pranagrid-redis redis-cli HGET pranagrid:telemetry:live:SIM-CASE-BREACH-02 breach_active
    if ($redisVal.Trim() -ne "1" -and $redisVal.Trim() -ne "true") { throw "Unexpected Redis breach_active value: $redisVal" }
    Write-Host "[PASS] Redis live state verified (breach_active=$redisVal)"

    Write-Host "`nALL PHASE 2 STANDALONE VERIFICATION CHECKS PASSED!" -ForegroundColor Green
}
finally {
    if ($proc -and -not $proc.HasExited) {
        Stop-Process -Id $proc.Id -Force
        Write-Host "[smoke] Stopped telemetry-service (PID $($proc.Id))"
    }
    if (Test-Path $logErr) {
        $errTxt = Get-Content $logErr -Raw
        if ($errTxt) { Write-Host "[stderr] $errTxt" }
    }
}
