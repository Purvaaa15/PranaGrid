# =============================================================================
# PranaGrid — Create Initial Redpanda Topics (PowerShell)
# =============================================================================
# Matches docs/architecture/EVENT_REGISTRY.md.
# Safe to re-run; existing topics are reported and skipped.
# =============================================================================

param(
    [string]$Container = "pranagrid-redpanda",
    [int]$Partitions = 1,
    [int]$Replicas = 1
)

$ErrorActionPreference = "Continue"

$coreTopics = @(
    "telemetry.raw",
    "telemetry.updated",
    "telemetry.breach",
    "viability.warning",
    "organ.allocated",
    "waitlist.updated",
    "hospital.registered",
    "allocation.approval_required",
    "hospital.readiness_requested",
    "hospital.icu_unavailable",
    "reroute.proposed",
    "compliance.verified",
    "reroute.approved",
    "reroute.rejected",
    "emergency.workflow_completed",
    "sensor.offline"
)

$dlqTopics = @(
    "telemetry.raw.dlq",
    "telemetry.breach.dlq",
    "viability.warning.dlq",
    "organ.allocated.dlq",
    "reroute.proposed.dlq"
)

Write-Host "[topics] Creating core topics on $Container (partitions=$Partitions, replicas=$Replicas)..."
foreach ($topic in $coreTopics) {
    $output = docker exec $Container rpk topic create $topic `
        --partitions $Partitions `
        --replicas $Replicas `
        -c retention.ms=604800000 2>&1
    Write-Host "  - $topic : $output"
}

Write-Host "[topics] Creating DLQ topics (14-day retention)..."
foreach ($topic in $dlqTopics) {
    $output = docker exec $Container rpk topic create $topic `
        --partitions $Partitions `
        --replicas $Replicas `
        -c retention.ms=1209600000 2>&1
    Write-Host "  - $topic : $output"
}

Write-Host "`n[topics] Current topic list:"
docker exec $Container rpk topic list
