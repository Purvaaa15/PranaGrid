# =============================================================================
# PranaGrid Phase 0 — Infrastructure Verification Script
# =============================================================================
# Verifies:
#   1. All 3 containers are running and healthy
#   2. Redpanda cluster health + produce/consume roundtrip on a test topic
#   3. PostgreSQL connectivity, isolated DBs, TimescaleDB & pgvector extensions
#   4. Redis authenticated PING + SET/GET/DEL roundtrip
#   5. Resource usage snapshot (docker stats --no-stream)
# =============================================================================

param(
    [string]$EnvFile = (Join-Path (Resolve-Path (Join-Path $PSScriptRoot "..\..")) ".env")
)

$ErrorActionPreference = "Stop"

# Parse simple KEY=VALUE entries from .env
$envMap = @{}
if (Test-Path $EnvFile) {
    Get-Content $EnvFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $idx = $line.IndexOf("=")
            $key = $line.Substring(0, $idx).Trim()
            $val = $line.Substring($idx + 1).Trim()
            $envMap[$key] = $val
        }
    }
}

$pgAdmin = if ($envMap["POSTGRES_SUPERUSER"]) { $envMap["POSTGRES_SUPERUSER"] } else { "pranagrid_admin" }
$allocDb = if ($envMap["ALLOCATION_DB_NAME"]) { $envMap["ALLOCATION_DB_NAME"] } else { "pranagrid_allocation" }
$telemDb = if ($envMap["TELEMETRY_DB_NAME"]) { $envMap["TELEMETRY_DB_NAME"] } else { "pranagrid_telemetry" }
$coordDb = if ($envMap["COORDINATOR_DB_NAME"]) { $envMap["COORDINATOR_DB_NAME"] } else { "pranagrid_coordinator" }
$allocUser = if ($envMap["ALLOCATION_DB_USER"]) { $envMap["ALLOCATION_DB_USER"] } else { "allocation_user" }
$telemUser = if ($envMap["TELEMETRY_DB_USER"]) { $envMap["TELEMETRY_DB_USER"] } else { "telemetry_user" }
$coordUser = if ($envMap["COORDINATOR_DB_USER"]) { $envMap["COORDINATOR_DB_USER"] } else { "coordinator_user" }
$redisPass = if ($envMap["REDIS_PASSWORD"]) { $envMap["REDIS_PASSWORD"] } else { "" }

$failures = 0

function Check-Step([string]$Name, [scriptblock]$Action) {
    Write-Host "`n[CHECK] $Name" -ForegroundColor Cyan
    try {
        & $Action
        Write-Host "[PASS]  $Name" -ForegroundColor Green
    } catch {
        Write-Host "[FAIL]  $Name : $_" -ForegroundColor Red
        $script:failures++
    }
}

Check-Step "Container health status" {
    foreach ($c in @("pranagrid-redpanda", "pranagrid-postgres", "pranagrid-redis")) {
        $status = docker inspect --format "{{.State.Health.Status}}" $c
        Write-Host "  $c -> $status"
        if ($status -ne "healthy") {
            throw "$c is not healthy (status: $status)"
        }
    }
}

Check-Step "Redpanda cluster health & roundtrip" {
    $health = docker exec pranagrid-redpanda rpk cluster health
    $healthText = ($health | Out-String)
    Write-Host $healthText.TrimEnd()
    if ($healthText -notmatch "Healthy:\s+true") {
        throw "Redpanda cluster is not reporting Healthy: true"
    }
    $probeTopic = "_pranagrid.health.probe"
    $payload = "probe-$([Guid]::NewGuid().ToString('N'))"
    docker exec pranagrid-redpanda rpk topic create $probeTopic --partitions 1 --replicas 1 2>&1 | Out-Null
    $payload | docker exec -i pranagrid-redpanda rpk topic produce $probeTopic | Out-Null
    $consumed = docker exec pranagrid-redpanda rpk topic consume $probeTopic --num 1 --offset start
    $consumedText = ($consumed | Out-String)
    docker exec pranagrid-redpanda rpk topic delete $probeTopic 2>&1 | Out-Null
    if ($consumedText -notmatch $payload) {
        throw "Did not consume expected probe payload"
    }
    Write-Host "  Roundtrip payload verified: $payload"
}

Check-Step "PostgreSQL databases & extensions (TimescaleDB + pgvector)" {
    $allocExts = docker exec pranagrid-postgres psql -U $pgAdmin -d $allocDb -tAc "SELECT string_agg(extname, ',' ORDER BY extname) FROM pg_extension;"
    $telemExts = docker exec pranagrid-postgres psql -U $pgAdmin -d $telemDb -tAc "SELECT string_agg(extname, ',' ORDER BY extname) FROM pg_extension;"
    $coordExts = docker exec pranagrid-postgres psql -U $pgAdmin -d $coordDb -tAc "SELECT string_agg(extname, ',' ORDER BY extname) FROM pg_extension;"
    Write-Host "  $allocDb extensions: $allocExts"
    Write-Host "  $telemDb extensions: $telemExts"
    Write-Host "  $coordDb extensions: $coordExts"
    if ($telemExts -notmatch "timescaledb") { throw "timescaledb extension missing in $telemDb" }
    if ($coordExts -notmatch "vector") { throw "pgvector (vector) extension missing in $coordDb" }
    if ($allocExts -notmatch "pgcrypto") { throw "pgcrypto extension missing in $allocDb" }
}

Check-Step "PostgreSQL least-privilege DB isolation" {
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        # allocation_user must NOT be able to connect to telemetry DB
        $null = docker exec -e "PGPASSWORD=$($envMap['ALLOCATION_DB_PASSWORD'])" pranagrid-postgres psql -U $allocUser -d $telemDb -c "SELECT 1;" 2>&1
        if ($LASTEXITCODE -eq 0) {
            throw "Isolation breach: $allocUser was able to connect to $telemDb"
        }
        Write-Host "  Confirmed $allocUser denied access to $telemDb"
        # telemetry_user must NOT be able to connect to coordinator DB
        $null = docker exec -e "PGPASSWORD=$($envMap['TELEMETRY_DB_PASSWORD'])" pranagrid-postgres psql -U $telemUser -d $coordDb -c "SELECT 1;" 2>&1
        if ($LASTEXITCODE -eq 0) {
            throw "Isolation breach: $telemUser was able to connect to $coordDb"
        }
        Write-Host "  Confirmed $telemUser denied access to $coordDb"
        # coordinator_user must NOT be able to connect to allocation DB
        $null = docker exec -e "PGPASSWORD=$($envMap['COORDINATOR_DB_PASSWORD'])" pranagrid-postgres psql -U $coordUser -d $allocDb -c "SELECT 1;" 2>&1
        if ($LASTEXITCODE -eq 0) {
            throw "Isolation breach: $coordUser was able to connect to $allocDb"
        }
        Write-Host "  Confirmed $coordUser denied access to $allocDb"
    } finally {
        $ErrorActionPreference = $prevEap
    }
}

Check-Step "Redis authenticated PING & SET/GET/DEL roundtrip" {
    $pong = docker exec -e "REDISCLI_AUTH=$redisPass" pranagrid-redis redis-cli ping
    if ($pong.Trim() -ne "PONG") { throw "Expected PONG, got: $pong" }
    $key = "pranagrid:probe:$([Guid]::NewGuid().ToString('N'))"
    docker exec -e "REDISCLI_AUTH=$redisPass" pranagrid-redis redis-cli SET $key "ok" EX 30 | Out-Null
    $val = docker exec -e "REDISCLI_AUTH=$redisPass" pranagrid-redis redis-cli GET $key
    docker exec -e "REDISCLI_AUTH=$redisPass" pranagrid-redis redis-cli DEL $key | Out-Null
    if ($val.Trim() -ne "ok") { throw "Redis GET mismatch: $val" }
    Write-Host "  Redis roundtrip verified"
}

Write-Host "`n[INFO] Resource Usage Snapshot (target combined <= 2.5 GB):" -ForegroundColor Yellow
docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}" pranagrid-redpanda pranagrid-postgres pranagrid-redis

if ($failures -gt 0) {
    Write-Host "`nVerification completed with $failures failure(s)." -ForegroundColor Red
    exit 1
}
Write-Host "`nAll Phase 0 infrastructure checks PASSED." -ForegroundColor Green
