# =============================================================================
# PranaGrid Phase 1 — Live Standalone Verification (allocation-service)
# =============================================================================
# Starts the packaged Spring Boot JAR against PostgreSQL (localhost:5433),
# executes the full end-to-end Phase 1 workflow via REST + JWT/RBAC, verifies
# Flyway + matching determinism + human-approval gate + Ed25519 checkpoint +
# CSV partial-success import + live DB tamper detection, then stops cleanly.
# =============================================================================

$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..\..")
$EnvFile = Join-Path $RepoRoot ".env"
$JarPath = Join-Path $RepoRoot "services\allocation-service\target\allocation-service-0.1.0-SNAPSHOT.jar"

# Load .env cleanly without echoing secret values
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
$env:ALLOCATION_DB_NAME = if ($envMap["ALLOCATION_DB_NAME"]) { $envMap["ALLOCATION_DB_NAME"] } else { "pranagrid_allocation" }
$env:ALLOCATION_DB_USER = if ($envMap["ALLOCATION_DB_USER"]) { $envMap["ALLOCATION_DB_USER"] } else { "allocation_user" }
$env:ALLOCATION_DB_PASSWORD = $envMap["ALLOCATION_DB_PASSWORD"]
$env:JWT_SECRET = $envMap["JWT_SECRET"]
$env:ALLOCATION_SERVICE_PORT = "18089"
$env:ALLOCATION_SEED_DEV_USERS = "true"
$env:DEV_ADMIN_PASSWORD = "SmokeAdminPass!$([Guid]::NewGuid().ToString('N').Substring(0,8))"
$env:DEV_COORDINATOR_PASSWORD = "SmokeCoordPass!$([Guid]::NewGuid().ToString('N').Substring(0,8))"
$env:DEV_SURGEON_PASSWORD = "SmokeSurgeonPass!$([Guid]::NewGuid().ToString('N').Substring(0,8))"
$env:DEV_AUDITOR_PASSWORD = "SmokeAuditorPass!$([Guid]::NewGuid().ToString('N').Substring(0,8))"

# Use unique suffix so repeated runs never collide
$sfx = [Guid]::NewGuid().ToString("N").Substring(0, 6).ToUpper()
$base = "http://127.0.0.1:18089"
$javaExe = "C:\Program Files\Java\jdk-23\bin\java.exe"

# Ensure dev test accounts are freshly seeded with this run's ephemeral passwords
docker exec pranagrid-postgres psql -U $envMap["POSTGRES_SUPERUSER"] -d $env:ALLOCATION_DB_NAME -v ON_ERROR_STOP=1 -c "DELETE FROM app_users WHERE email IN ('admin@pranagrid.local','coordinator@pranagrid.local','surgeon@pranagrid.local','auditor@pranagrid.local');" | Out-Null

$logOut = Join-Path $env:TEMP "pranagrid_alloc_smoke_out.log"
$logErr = Join-Path $env:TEMP "pranagrid_alloc_smoke_err.log"
Remove-Item $logOut,$logErr -Force -ErrorAction SilentlyContinue
Write-Host "[smoke] Starting allocation-service JAR on $base against localhost:$($env:POSTGRES_PORT)/$($env:ALLOCATION_DB_NAME)..."
$proc = Start-Process -FilePath $javaExe -ArgumentList @("-Xmx256m", "-jar", $JarPath) -RedirectStandardOutput $logOut -RedirectStandardError $logErr -PassThru -NoNewWindow

function Invoke-Api($Method, $Path, $Token, $Body) {
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $params = @{ Method = $Method; Uri = "$base$Path"; Headers = $headers; ContentType = "application/json" }
    if ($null -ne $Body) { $params["Body"] = ($Body | ConvertTo-Json -Depth 10 -Compress) }
    return Invoke-RestMethod @params
}

try {
    # 1. Wait for /actuator/health UP
    $ready = $false
    for ($i = 0; $i -lt 45; $i++) {
        Start-Sleep -Seconds 1
        try {
            $h = Invoke-RestMethod -Method GET -Uri "$base/actuator/health" -TimeoutSec 2
            if ($h.status -eq "UP") { $ready = $true; break }
        } catch {}
    }
    if (-not $ready) { throw "Service did not become healthy within 45s" }
    Write-Host "[PASS] Service healthy + Flyway migrations + Hibernate schema validate passed"

    # 2. Authenticate RBAC accounts (brief retry handles SeedDataRunner completing right after /health)
    $adminTok = $null
    for ($i = 0; $i -lt 10; $i++) {
        try {
            $adminTok = (Invoke-Api "POST" "/api/v1/auth/login" $null @{ email = "admin@pranagrid.local"; password = $env:DEV_ADMIN_PASSWORD }).data.accessToken
            break
        } catch { Start-Sleep -Seconds 1 }
    }
    $coordTok = (Invoke-Api "POST" "/api/v1/auth/login" $null @{ email = "coordinator@pranagrid.local"; password = $env:DEV_COORDINATOR_PASSWORD }).data.accessToken
    $surgTok  = (Invoke-Api "POST" "/api/v1/auth/login" $null @{ email = "surgeon@pranagrid.local"; password = $env:DEV_SURGEON_PASSWORD }).data.accessToken
    $audTok   = (Invoke-Api "POST" "/api/v1/auth/login" $null @{ email = "auditor@pranagrid.local"; password = $env:DEV_AUDITOR_PASSWORD }).data.accessToken
    if (-not ($adminTok -and $coordTok -and $surgTok -and $audTok)) { throw "Failed to obtain all RBAC JWTs" }
    Write-Host "[PASS] JWT login succeeded for SUPER_ADMIN, HOSPITAL_COORDINATOR, TRANSPLANT_SURGEON, COMPLIANCE_AUDITOR"

    # 3. Register, verify, and activate hospitals
    $h1 = (Invoke-Api "POST" "/api/v1/hospitals" $adminTok @{
        code = "AIIMS-$sfx"; name = "AIIMS Synthetic $sfx"; city = "New Delhi"; state = "Delhi"
        regionCode = "NORTH"; latitude = 28.5672; longitude = 77.2100
        licenseNumber = "LIC-A-$sfx"; contactEmail = "aiims.$sfx@demo.local"; transplantCapable = $true
    }).data
    $null = Invoke-Api "POST" "/api/v1/hospitals/$($h1.id)/verify" $adminTok $null
    $h1 = (Invoke-Api "POST" "/api/v1/hospitals/$($h1.id)/activate" $adminTok $null).data
    if ($h1.status -ne "ACTIVE") { throw "Hospital activation failed" }
    Write-Host "[PASS] Hospital registered, verified, and activated: $($h1.code)"

    # 4. Register 2 synthetic recipients (1 compatible, 1 incompatible) + waitlist
    $rOk = (Invoke-Api "POST" "/api/v1/recipients" $coordTok @{
        syntheticMrn = "MRN-OK-$sfx"; hospitalId = $h1.id; organNeeded = "KIDNEY"; bloodGroup = "A+"
        hlaAlleles = @("A*01", "B*08"); ageYears = 12; pediatricPriority = $true; clinicalUrgency = 4
        medicallyEligible = $true; eligibilityNotes = "Synthetic eligible pediatric case"
    }).data
    $rBad = (Invoke-Api "POST" "/api/v1/recipients" $coordTok @{
        syntheticMrn = "MRN-BAD-$sfx"; hospitalId = $h1.id; organNeeded = "KIDNEY"; bloodGroup = "B+"
        hlaAlleles = @("A*01"); ageYears = 45; pediatricPriority = $false; clinicalUrgency = 5
        medicallyEligible = $true; eligibilityNotes = "Synthetic incompatible blood group case"
    }).data
    $wOk  = (Invoke-Api "POST" "/api/v1/waitlist" $coordTok @{ recipientId = $rOk.id; reason = "Synthetic test listing" }).data
    $null = Invoke-Api "POST" "/api/v1/waitlist" $coordTok @{ recipientId = $rBad.id; reason = "Synthetic test listing" }
    Write-Host "[PASS] Recipients registered & waitlisted"

    # 5. Register donor organ (A- kidney)
    $donor = (Invoke-Api "POST" "/api/v1/donor-organs" $coordTok @{
        donorCode = "DON-$sfx"; retrievalHospitalId = $h1.id; organType = "KIDNEY"; bloodGroup = "A-"
        hlaAlleles = @("A*01", "B*08", "DRB1*03"); retrievedAt = (Get-Date).ToUniversalTime().ToString("o")
        syntheticData = $true; notes = "Synthetic Phase 1 smoke test"
    }).data
    Write-Host "[PASS] Donor organ registered: $($donor.donorCode)"

    # 6. Execute deterministic matching & verify reproduction
    $match = (Invoke-Api "POST" "/api/v1/matching/run" $coordTok @{ donorOrganId = $donor.id }).data
    if ($match.clinicalValidationStatus -ne "UNVALIDATED_SYNTHETIC_DEMO") { throw "Missing non-clinical policy flag" }
    if ($match.rankedEligible[0].syntheticMrn -ne $rOk.syntheticMrn) { throw "Unexpected top candidate" }
    $repro = (Invoke-Api "GET" "/api/v1/matching/runs/$($match.runId)/reproduce" $audTok $null).data
    if (-not $repro.deterministicMatch) { throw "Matching reproduction failed" }
    Write-Host "[PASS] Deterministic matching & bit-for-bit reproduction verified (runId=$($match.runId), top=$($match.rankedEligible[0].syntheticMrn), score=$($match.rankedEligible[0].totalScore))"

    # 7. Propose allocation (must start PENDING_APPROVAL) + verify RBAC blocks coordinator approval
    $alloc = (Invoke-Api "POST" "/api/v1/allocations" $coordTok @{
        matchingRunId = $match.runId; waitlistEntryId = $wOk.id
    }).data
    if ($alloc.status -ne "PENDING_APPROVAL") { throw "Allocation did not start in PENDING_APPROVAL" }

    $coordBlocked = $false
    try {
        $null = Invoke-Api "POST" "/api/v1/allocations/$($alloc.id)/approve" $coordTok @{ rationale = "Unauthorized attempt" }
    } catch {
        if ($_.Exception.Response.StatusCode.value__ -eq 403) { $coordBlocked = $true }
    }
    if (-not $coordBlocked) { throw "RBAC FAILED: coordinator was allowed to approve allocation" }
    Write-Host "[PASS] Human authorization gate enforced (PENDING_APPROVAL + coordinator blocked with 403)"

    # 8. Approve as TRANSPLANT_SURGEON
    $approved = (Invoke-Api "POST" "/api/v1/allocations/$($alloc.id)/approve" $surgTok @{
        rationale = "Approved synthetic test allocation after deterministic compatibility review"
    }).data
    if ($approved.status -ne "APPROVED") { throw "Allocation approval failed" }
    Write-Host "[PASS] Transplant surgeon approved allocation ($($approved.caseId))"

    # 9. Audit chain verify + Ed25519 checkpoint sign & verify
    $auditVerify = (Invoke-Api "GET" "/api/v1/audit/verify" $audTok $null).data
    if (-not $auditVerify.valid) { throw "Audit chain invalid before tamper test!" }
    $cp = (Invoke-Api "POST" "/api/v1/audit/checkpoints" $audTok $null).data
    $cpVerify = (Invoke-Api "GET" "/api/v1/audit/checkpoints/$($cp.id)/verify" $audTok $null).data
    if (-not ($cpVerify.signatureValid -and $cpVerify.ledgerTipMatches)) { throw "Checkpoint verification failed" }
    Write-Host "[PASS] Audit chain valid ($($auditVerify.totalRecordsChecked) events) + Ed25519 checkpoint signed & verified"

    # 10. CSV Bulk Import (1 valid + 1 duplicate + 1 invalid coordinate = PARTIAL_SUCCESS)
    $csvContent = @(
        "code,name,city,state,region_code,latitude,longitude,license_number,contact_email,transplant_capable",
        "CSV1-$sfx,CSV Valid Hosp,Pune,MH,WEST,18.5204,73.8567,LIC-C1-$sfx,c1.$sfx@demo.local,true",
        "CSV1-$sfx,CSV Dup Hosp,Pune,MH,WEST,18.5204,73.8567,LIC-C2-$sfx,c2.$sfx@demo.local,true",
        "CSV2-$sfx,CSV Bad Coord,Chennai,TN,SOUTH,999.0,80.2707,LIC-C3-$sfx,c3.$sfx@demo.local,true"
    ) -join "`n"
    $tmpCsv = Join-Path $env:TEMP "pranagrid_hospitals_$sfx.csv"
    Set-Content -Path $tmpCsv -Value $csvContent -Encoding UTF8
    $boundary = [Guid]::NewGuid().ToString()
    $fileBytes = [System.IO.File]::ReadAllBytes($tmpCsv)
    $enc = [System.Text.Encoding]::UTF8
    $bodyParts = "--$boundary`r`nContent-Disposition: form-data; name=`"file`"; filename=`"hospitals.csv`"`r`nContent-Type: text/csv`r`n`r`n" +
                 $enc.GetString($fileBytes) + "`r`n--$boundary--`r`n"
    $importResp = Invoke-RestMethod -Method POST -Uri "$base/api/v1/imports/hospitals" `
        -Headers @{ Authorization = "Bearer $adminTok" } `
        -ContentType "multipart/form-data; boundary=$boundary" `
        -Body $enc.GetBytes($bodyParts)
    Remove-Item $tmpCsv -Force -ErrorAction SilentlyContinue
    if ($importResp.data.status -ne "PARTIAL_SUCCESS" -or $importResp.data.succeededRows -ne 1 -or $importResp.data.duplicateRows -ne 1 -or $importResp.data.failedRows -ne 1) {
        throw "Unexpected CSV import stats: $($importResp.data | ConvertTo-Json -Compress)"
    }
    Write-Host "[PASS] CSV bulk import returned PARTIAL_SUCCESS (1 ok, 1 dup, 1 invalid)"

    # 11. Fairness summary + Outbox rows check
    $fairness = (Invoke-Api "GET" "/api/v1/matching/fairness-summary" $audTok $null).data
    $outboxCount = docker exec pranagrid-postgres psql -U $envMap["POSTGRES_SUPERUSER"] -d $env:ALLOCATION_DB_NAME -tAc "SELECT count(*) FROM outbox_events;"
    Write-Host "[PASS] Fairness summary (runs=$($fairness.totalMatchingRuns)) + Outbox events persisted (count=$($outboxCount.Trim()))"

    # 12. Live Tamper Detection test (simulate rogue DBA modifying row #1 via stdin SQL, verify detection, then restore!)
    $origPayload = docker exec pranagrid-postgres psql -U $envMap["POSTGRES_SUPERUSER"] -d $env:ALLOCATION_DB_NAME -tAc "SELECT canonical_payload FROM audit_events WHERE seq_no = 1;"
    $origPayloadTrim = ($origPayload | Out-String).Trim()
    $tamperSql = "ALTER TABLE audit_events DISABLE TRIGGER trg_audit_events_append_only;`nUPDATE audit_events SET canonical_payload = `$pg`${`"tampered`":true}`$pg`$ WHERE seq_no = 1;`nALTER TABLE audit_events ENABLE TRIGGER trg_audit_events_append_only;"
    $tamperSql | docker exec -i pranagrid-postgres psql -U $envMap["POSTGRES_SUPERUSER"] -d $env:ALLOCATION_DB_NAME -v ON_ERROR_STOP=1 | Out-Null
    $tamperedVerify = (Invoke-Api "GET" "/api/v1/audit/verify" $audTok $null).data
    # Restore exact original payload immediately via dollar-quoted stdin SQL
    $restoreSql = "ALTER TABLE audit_events DISABLE TRIGGER trg_audit_events_append_only;`nUPDATE audit_events SET canonical_payload = `$pg`$$origPayloadTrim`$pg`$ WHERE seq_no = 1;`nALTER TABLE audit_events ENABLE TRIGGER trg_audit_events_append_only;"
    $restoreSql | docker exec -i pranagrid-postgres psql -U $envMap["POSTGRES_SUPERUSER"] -d $env:ALLOCATION_DB_NAME -v ON_ERROR_STOP=1 | Out-Null
    $restoredVerify = (Invoke-Api "GET" "/api/v1/audit/verify" $audTok $null).data

    if ($tamperedVerify.valid -or -not ($tamperedVerify.failures | Where-Object { $_.failureType -eq "PAYLOAD_HASH_MISMATCH" })) {
        throw "Tamper detection FAILED!"
    }
    if (-not $restoredVerify.valid) {
        throw "Restored chain failed verification!"
    }
    Write-Host "[PASS] Live PostgreSQL tamper detection verified (PAYLOAD_HASH_MISMATCH detected & restored to valid=true)"
    Write-Host "`nALL PHASE 1 STANDALONE VERIFICATION CHECKS PASSED!" -ForegroundColor Green
}
finally {
    if ($proc -and -not $proc.HasExited) {
        Stop-Process -Id $proc.Id -Force
        Write-Host "[smoke] Stopped allocation-service (PID $($proc.Id))"
    }
    if (Test-Path $logOut) {
        Get-Content $logOut | Where-Object { $_ -match 'Seed|WARN|ERROR|Skipping' } | Select-Object -Last 15 | ForEach-Object { Write-Host "[log] $_" }
    }
}
