#!/usr/bin/env bash
# =============================================================================
# PranaGrid — Create Initial Redpanda Topics (Single-Node Dev Defaults)
# =============================================================================
# Topics match docs/architecture/EVENT_REGISTRY.md.
# DLQ topics are provisioned alongside core topics for retry/failure isolation.
# =============================================================================

set -euo pipefail

CONTAINER="${REDPANDA_CONTAINER:-pranagrid-redpanda}"
PARTITIONS="${TOPIC_PARTITIONS:-1}"
REPLICAS="${TOPIC_REPLICAS:-1}"

CORE_TOPICS=(
  "telemetry.raw"
  "telemetry.updated"
  "telemetry.breach"
  "viability.warning"
  "organ.allocated"
  "waitlist.updated"
  "hospital.registered"
  "allocation.approval_required"
  "hospital.readiness_requested"
  "hospital.icu_unavailable"
  "reroute.proposed"
  "compliance.verified"
  "reroute.approved"
  "reroute.rejected"
  "emergency.workflow_completed"
  "sensor.offline"
)

DLQ_TOPICS=(
  "telemetry.raw.dlq"
  "telemetry.breach.dlq"
  "viability.warning.dlq"
  "organ.allocated.dlq"
  "reroute.proposed.dlq"
)

echo "[topics] Creating core topics on ${CONTAINER} (partitions=${PARTITIONS}, replicas=${REPLICAS})..."
for topic in "${CORE_TOPICS[@]}"; do
  docker exec "${CONTAINER}" rpk topic create "${topic}" \
    --partitions "${PARTITIONS}" \
    --replicas "${REPLICAS}" \
    -c retention.ms=604800000 2>&1 || true
done

echo "[topics] Creating DLQ topics (14-day retention)..."
for topic in "${DLQ_TOPICS[@]}"; do
  docker exec "${CONTAINER}" rpk topic create "${topic}" \
    --partitions "${PARTITIONS}" \
    --replicas "${REPLICAS}" \
    -c retention.ms=1209600000 2>&1 || true
done

echo "[topics] Current topic list:"
docker exec "${CONTAINER}" rpk topic list
