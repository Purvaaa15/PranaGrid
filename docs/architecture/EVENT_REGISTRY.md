# PranaGrid Event Registry

Single source of truth for Redpanda topics, ownership, and delivery semantics.

## Standard Envelope

All events MUST conform to [`contracts/events/envelope.schema.json`](../../contracts/events/envelope.schema.json):

```json
{
  "event_id": "uuid",
  "event_type": "telemetry.breach",
  "event_version": 1,
  "occurred_at": "2026-12-19T18:00:00Z",
  "producer": "telemetry-service",
  "correlation_id": "uuid",
  "case_id": "case-123",
  "causation_id": "uuid",
  "payload": {}
}
```

## Topic Registry

| Topic | Producer | Consumers | DLQ | Retention (dev) |
|---|---|---|---|---|
| `telemetry.raw` | IoT Simulator | `telemetry-service` | `telemetry.raw.dlq` | 7 days |
| `telemetry.updated` | `telemetry-service` | `realtime-hub` | — | 7 days |
| `telemetry.breach` | `telemetry-service` | `coordinator-agent`, `realtime-hub` | `telemetry.breach.dlq` | 7 days |
| `viability.warning` | `telemetry-service` | `coordinator-agent`, `realtime-hub` | `viability.warning.dlq` | 7 days |
| `sensor.offline` | `telemetry-service` | `coordinator-agent`, `realtime-hub` | — | 7 days |
| `organ.allocated` | `allocation-service` | `telemetry-service`, `realtime-hub` | `organ.allocated.dlq` | 7 days |
| `waitlist.updated` | `allocation-service` | `realtime-hub` | — | 7 days |
| `hospital.registered` | `allocation-service` | `realtime-hub` | — | 7 days |
| `allocation.approval_required` | `allocation-service` | `realtime-hub` | — | 7 days |
| `hospital.readiness_requested` | `coordinator-agent` | Hospital readiness consumers | — | 7 days |
| `hospital.icu_unavailable` | Hospital Readiness Module | `coordinator-agent`, `realtime-hub` | — | 7 days |
| `reroute.proposed` | `coordinator-agent` | `allocation-service`, `realtime-hub` | `reroute.proposed.dlq` | 7 days |
| `compliance.verified` | `coordinator-agent` | `allocation-service`, `realtime-hub` | — | 7 days |
| `reroute.approved` | `allocation-service` | `realtime-hub`, `telemetry-service` | — | 7 days |
| `reroute.rejected` | `allocation-service` | `realtime-hub` | — | 7 days |
| `emergency.workflow_completed` | `coordinator-agent` | `realtime-hub` | — | 7 days |

All DLQ topics retain messages for **14 days** (`retention.ms=1209600000`).

## Delivery & Reliability Rules

1. **At-least-once delivery:** Consumers MUST handle duplicate `event_id` values idempotently.
2. **Ordering & delayed events:** Consumers key by `case_id` and reconcile out-of-order timestamps using `occurred_at`.
3. **Bounded retries:** Transient failures use exponential backoff; poison messages route to `*.dlq` with original headers and error context.
4. **Schema evolution:** Additive optional fields only within the same `event_version`; breaking changes require incrementing `event_version`.
