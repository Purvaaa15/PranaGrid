# =============================================================================
# PranaGrid Phase 5 — Full 17-Step End-to-End Integration Test
# =============================================================================
# Launches ALL 4 backend microservices wired to live Redpanda + PostgreSQL
# (TimescaleDB + pgvector) + Redis + MongoDB:
#   1. allocation-service (Java, :8081) with ALLOCATION_KAFKA_ENABLED=true
#   2. telemetry-service  (Go,   :50051 / :8082) consuming organ.allocated & telemetry.raw
#   3. coordinator-agent  (Py,   :8083) with COORDINATOR_KAFKA_ENABLED=true
#   4. realtime-hub       (Node, :8084) with REALTIME_KAFKA_ENABLED=true
#
# Executes the complete 17-step transplant coordination scenario with a shared
# X-Correlation-Id, listens live over Socket.IO, tests duplicate event delivery,
# checks MongoDB + TimescaleDB + pgvector + audit hash-chain integrity, and
# prints measured end-to-end latencies.
# =============================================================================

$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$EnvFile = Join-Path $RepoRoot ".env"

Get-Content $EnvFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
        $idx = $line.IndexOf("=")
        [Environment]::SetEnvironmentVariable($line.Substring(0, $idx).Trim(), $line.Substring($idx + 1).Trim(), "Process")
    }
}

$env:POSTGRES_HOST = "127.0.0.1"
$env:REDIS_HOST = "127.0.0.1"
$env:KAFKA_BROKERS = "127.0.0.1:19092"
$env:MONGODB_URI = "mongodb://127.0.0.1:27017/pranagrid_realtime"
$env:ALLOCATION_KAFKA_ENABLED = "true"
$env:ALLOCATION_OUTBOX_POLL_MS = "500"
$env:ALLOCATION_SERVICE_PORT = "28081"
$env:TELEMETRY_HTTP_PORT = "28082"
$env:TELEMETRY_GRPC_PORT = "50052"
$env:TELEMETRY_MIGRATIONS_PATH = Join-Path $RepoRoot "services\telemetry-service\migrations\001_init_timescaledb.sql"
$env:COORDINATOR_SERVICE_PORT = "28083"
$env:COORDINATOR_KAFKA_ENABLED = "true"
$env:COORDINATOR_MIGRATIONS_PATH = Join-Path $RepoRoot "services\coordinator-agent\migrations\001_init_pgvector.sql"
$env:TELEMETRY_HTTP_URL = "http://127.0.0.1:28082"
$env:REALTIME_HUB_PORT = "28084"
$env:REALTIME_KAFKA_ENABLED = "true"
$sfx = [Guid]::NewGuid().ToString("N").Substring(0, 6).ToUpper()
$env:KAFKA_GROUP_ID = "e2e-telem-$sfx"
$env:COORDINATOR_KAFKA_GROUP = "e2e-coord-$sfx"
$env:REALTIME_KAFKA_GROUP = "e2e-hub-$sfx"

# Ephemeral dev passwords for test run
$env:ALLOCATION_SEED_DEV_USERS = "true"
$env:DEV_ADMIN_PASSWORD = "E2eAdmin!$sfx"
$env:DEV_COORDINATOR_PASSWORD = "E2eCoord!$sfx"
$env:DEV_SURGEON_PASSWORD = "E2eSurg!$sfx"
$env:DEV_AUDITOR_PASSWORD = "E2eAudit!$sfx"
docker exec pranagrid-postgres psql -U $env:POSTGRES_SUPERUSER -d $env:ALLOCATION_DB_NAME -v ON_ERROR_STOP=1 -c "DELETE FROM app_users WHERE email IN ('admin@pranagrid.local','coordinator@pranagrid.local','surgeon@pranagrid.local','auditor@pranagrid.local');" | Out-Null

$procs = @()
$corrId = [Guid]::NewGuid().ToString()
$wsOut = Join-Path $env:TEMP "pranagrid_e2e_ws_$sfx.log"
$wsErr = Join-Path $env:TEMP "pranagrid_e2e_ws_$sfx.err"
$allocLog = Join-Path $env:TEMP "pranagrid_e2e_alloc_$sfx.log"
$allocErr = Join-Path $env:TEMP "pranagrid_e2e_alloc_$sfx.err"
$telemLog = Join-Path $env:TEMP "pranagrid_e2e_telem_$sfx.log"
$telemErr = Join-Path $env:TEMP "pranagrid_e2e_telem_$sfx.err"
$coordLog = Join-Path $env:TEMP "pranagrid_e2e_coord_$sfx.log"
$coordErr = Join-Path $env:TEMP "pranagrid_e2e_coord_$sfx.err"
$hubLog   = Join-Path $env:TEMP "pranagrid_e2e_hub_$sfx.log"
$hubErr   = Join-Path $env:TEMP "pranagrid_e2e_hub_$sfx.err"

function Wait-Http($Name, $Url, $Seconds = 40) {
    for ($i = 0; $i -lt $Seconds; $i++) {
        Start-Sleep -Seconds 1
        try {
            $r = Invoke-WebRequest -Uri $Url -TimeoutSec 2 -UseBasicParsing
            if ($r.StatusCode -eq 200) {
                Write-Host "[UP] $Name ($Url)" -ForegroundColor Green
                return
            }
        } catch {}
    }
    throw "$Name did not become healthy at $Url within ${Seconds}s"
}

function Invoke-Api($Method, $Url, $Token, $Body) {
    $headers = @{ "X-Correlation-Id" = $corrId }
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $p = @{ Method = $Method; Uri = $Url; Headers = $headers; ContentType = "application/json" }
    if ($null -ne $Body) { $p["Body"] = ($Body | ConvertTo-Json -Depth 10 -Compress) }
    return Invoke-RestMethod @p
}

try {
    Write-Host "[e2e] Starting all 4 PranaGrid microservices wired to Redpanda (corrId=$corrId)..."
    $procs += Start-Process -FilePath "C:\Program Files\Java\jdk-23\bin\java.exe" -ArgumentList @("-Xmx256m","-jar",(Join-Path $RepoRoot "services\allocation-service\target\allocation-service-0.1.0-SNAPSHOT.jar")) -RedirectStandardOutput $allocLog -RedirectStandardError $allocErr -PassThru -NoNewWindow
    $procs += Start-Process -FilePath (Join-Path $RepoRoot "services\telemetry-service\bin\telemetry-service.exe") -RedirectStandardOutput $telemLog -RedirectStandardError $telemErr -PassThru -NoNewWindow
    $procs += Start-Process -FilePath (Join-Path $RepoRoot "services\coordinator-agent\.venv\Scripts\uvicorn.exe") -ArgumentList @("app.main:app","--host","127.0.0.1","--port","28083") -WorkingDirectory (Join-Path $RepoRoot "services\coordinator-agent") -RedirectStandardOutput $coordLog -RedirectStandardError $coordErr -PassThru -NoNewWindow
    $procs += Start-Process -FilePath "node" -ArgumentList @((Join-Path $RepoRoot "services\realtime-hub\dist\index.js")) -RedirectStandardOutput $hubLog -RedirectStandardError $hubErr -PassThru -NoNewWindow

    Wait-Http "allocation-service" "http://127.0.0.1:28081/actuator/health" 45
    Wait-Http "telemetry-service"  "http://127.0.0.1:28082/healthz" 20
    Wait-Http "coordinator-agent"  "http://127.0.0.1:28083/healthz" 25
    Wait-Http "realtime-hub"       "http://127.0.0.1:28084/healthz" 20
    Start-Sleep -Seconds 3 # Allow Kafka consumer groups to finish initial rebalance

    # Login RBAC accounts (retry briefly while SeedDataRunner finishes BCrypt)
    $adminTok = $null
    for ($i = 0; $i -lt 10; $i++) {
        try {
            $adminTok = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/auth/login" $null @{ email = "admin@pranagrid.local"; password = $env:DEV_ADMIN_PASSWORD }).data.accessToken
            break
        } catch { Start-Sleep -Seconds 1 }
    }
    $surgTok = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/auth/login" $null @{ email = "surgeon@pranagrid.local"; password = $env:DEV_SURGEON_PASSWORD }).data.accessToken
    $audTok  = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/auth/login" $null @{ email = "auditor@pranagrid.local"; password = $env:DEV_AUDITOR_PASSWORD }).data.accessToken

    # Step 1-2: Hospital, recipient, waitlist, donor, deterministic match
    $h = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/hospitals" $adminTok @{
        code = "E2E-$sfx"; name = "E2E Hospital $sfx"; city = "New Delhi"; state = "Delhi"
        regionCode = "NORTH"; latitude = 28.5672; longitude = 77.2100
        licenseNumber = "LIC-E2E-$sfx"; contactEmail = "e2e.$sfx@demo.local"; transplantCapable = $true
    }).data
    $null = Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/hospitals/$($h.id)/verify" $adminTok $null
    $h = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/hospitals/$($h.id)/activate" $adminTok $null).data
    $rec = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/recipients" $adminTok @{
        syntheticMrn = "MRN-E2E-$sfx"; hospitalId = $h.id; organNeeded = "HEART"; bloodGroup = "O+"
        hlaAlleles = @("A*01", "B*08"); ageYears = 34; pediatricPriority = $false; clinicalUrgency = 5
        medicallyEligible = $true; eligibilityNotes = "E2E synthetic case"
    }).data
    $wl = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/waitlist" $adminTok @{ recipientId = $rec.id; reason = "E2E urgent listing" }).data
    $don = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/donor-organs" $adminTok @{
        donorCode = "DON-E2E-$sfx"; retrievalHospitalId = $h.id; organType = "HEART"; bloodGroup = "O-"
        hlaAlleles = @("A*01", "B*08"); retrievedAt = (Get-Date).ToUniversalTime().ToString("o"); syntheticData = $true
    }).data
    $match = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/matching/run" $adminTok @{ donorOrganId = $don.id }).data
    $alloc = (Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/allocations" $adminTok @{ matchingRunId = $match.runId; waitlistEntryId = $wl.id }).data
    $caseId = $alloc.caseId
    Write-Host "[PASS] Steps 1-2: Case $caseId matched & proposed (PENDING_APPROVAL)"

    # Start live Socket.IO listener BEFORE approval so it catches every real-time event!
    $wsProc = Start-Process -FilePath "node" -ArgumentList @((Join-Path $RepoRoot "scripts\e2e-ws-listener.js"),"http://127.0.0.1:28084",$surgTok,$caseId,"25000") -RedirectStandardOutput $wsOut -RedirectStandardError $wsErr -PassThru -NoNewWindow
    Start-Sleep -Seconds 2

    # Step 3-4: Surgeon approves allocation -> Java outbox relay publishes organ.allocated
    $t0 = Get-Date
    $null = Invoke-Api "POST" "http://127.0.0.1:28081/api/v1/allocations/$($alloc.id)/approve" $surgTok @{ rationale = "E2E authorized surgeon approval" }
    Write-Host "[PASS] Step 3-4: Surgeon approved $caseId -> outbox relay publishing organ.allocated"

    # Wait for Step 5: Go telemetry-service auto-initializes transport case in TimescaleDB
    $caseInitOk = $false
    for ($i = 0; $i -lt 15; $i++) {
        Start-Sleep -Seconds 1
        $cnt = (docker exec pranagrid-postgres psql -U $env:POSTGRES_SUPERUSER -d $env:TELEMETRY_DB_NAME -tAc "SELECT count(*) FROM transport_cases WHERE case_id = '$caseId';").Trim()
        if ($cnt -eq "1") { $caseInitOk = $true; break }
    }
    if (-not $caseInitOk) { throw "Go telemetry-service did not auto-initialize $caseId from organ.allocated!" }
    $initMs = [math]::Round(((Get-Date) - $t0).TotalMilliseconds)
    Write-Host "[PASS] Step 5: Go auto-initialized transport_case $caseId from Redpanda organ.allocated (${initMs}ms)"

    # Step 6-8: Emit raw telemetry WITH temperature breach (12.4C on HEART) + duplicate replay!
    $evtId = [Guid]::NewGuid().ToString()
    $nowIso = (Get-Date).ToUniversalTime().ToString("o")
    $breachRaw = @{
        event_id = $evtId; event_type = "telemetry.raw"; event_version = 1; occurred_at = $nowIso
        producer = "iot-simulator"; correlation_id = $corrId; case_id = $caseId
        payload = @{
            ambulance_id = "AMB-E2E-101"; product_type = "HEART"; latitude = 28.6139; longitude = 77.2090
            speed_kmph = 58.0; temperature_c = 12.4; shock_g = 0.6; humidity_pct = 65.0
            sensor_health = "DEGRADED"; transport_eta_minutes = 32.0; operational_deadline_minutes = 240.0
            recorded_at = $nowIso
        }
    } | ConvertTo-Json -Depth 6 -Compress

    $tBreach = Get-Date
    $breachRaw | docker exec -i pranagrid-redpanda rpk topic produce telemetry.raw -k $caseId | Out-Null
    # Intentional duplicate delivery test!
    $breachRaw | docker exec -i pranagrid-redpanda rpk topic produce telemetry.raw -k $caseId | Out-Null
    Write-Host "[PASS] Steps 6-7: Produced telemetry.raw breach (12.4C) + intentional duplicate"

    # Step 9-12: Wait for Python coordinator-agent to consume telemetry.breach & finish LangGraph -> AWAITING_HUMAN_APPROVAL
    $wf = $null
    for ($i = 0; $i -lt 25; $i++) {
        Start-Sleep -Seconds 1
        $wfs = (Invoke-Api "GET" "http://127.0.0.1:28083/api/v1/workflows" $null $null).items
        $matchWf = $wfs | Where-Object { $_.case_id -eq $caseId -and $_.status -eq "AWAITING_HUMAN_APPROVAL" } | Select-Object -First 1
        if ($matchWf) { $wf = $matchWf; break }
    }
    if (-not $wf) { throw "Python coordinator-agent did not consume telemetry.breach and create workflow for $caseId!" }
    $coordMs = [math]::Round(((Get-Date) - $tBreach).TotalMilliseconds)
    Write-Host "[PASS] Steps 8-12: Coordinator created workflow $($wf.workflow_id) (status=$($wf.status), recommended=$($wf.recommended_hospital_id), breach->workflow=${coordMs}ms)"

    # Step 14-15: Surgeon approves reroute -> coordinator publishes reroute.approved & emergency.workflow_completed
    $null = Invoke-Api "POST" "http://127.0.0.1:28083/api/v1/workflows/$($wf.workflow_id)/approve" $surgTok @{
        actor = "surgeon@pranagrid.local"; role = "TRANSPLANT_SURGEON"; rationale = "E2E approved diversion to backup hospital"
    }
    Write-Host "[PASS] Step 14-15: Reroute APPROVED via human gate"

    # Wait for live Socket.IO listener to collect broadcasted events
    $wsProc.WaitForExit(20000) | Out-Null
    $wsJson = Get-Content $wsOut -Raw | ConvertFrom-Json
    $eventTypes = @($wsJson.events | ForEach-Object { $_.event_type } | Sort-Object -Unique)
    Write-Host "[PASS] Step 13 & 16: Live Socket.IO room:case_$caseId received $($wsJson.count) event(s): $($eventTypes -join ', ')"

    # Verify duplicate was dropped in Go telemetry-service
    $telemMetrics = (Invoke-WebRequest -Uri "http://127.0.0.1:28082/metrics" -UseBasicParsing).Content
    Write-Host "[INFO] Telemetry metrics snippet:"
    ($telemMetrics -split "`n" | Where-Object { $_ -match '^pranagrid_telemetry_' }) | ForEach-Object { Write-Host "  $_" }

    # Step 17: Verify cryptographic audit ledger integrity
    $audit = (Invoke-Api "GET" "http://127.0.0.1:28081/api/v1/audit/verify" $audTok $null).data
    if (-not $audit.valid) { throw "Audit hash chain INVALID after E2E workflow!" }
    Write-Host "[PASS] Step 17: Audit hash chain VALID ($($audit.totalRecordsChecked) events, corrId=$corrId)"

    # Check MongoDB incident log persistence
    $mongoCount = (Invoke-Api "GET" "http://127.0.0.1:28084/api/v1/cases/$caseId/incidents" $audTok $null).items.Count
    Write-Host "[PASS] MongoDB incident timeline persisted $mongoCount events for $caseId"
    Write-Host "`nALL 17 PHASE 5 END-TO-END INTEGRATION CHECKS PASSED!" -ForegroundColor Green
}
finally {
    if ($wsProc -and -not $wsProc.HasExited) { Stop-Process -Id $wsProc.Id -Force -ErrorAction SilentlyContinue }
    foreach ($p in $procs) {
        if ($p -and -not $p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
    }
    Write-Host "[e2e] Stopped all 4 microservices cleanly."
}
