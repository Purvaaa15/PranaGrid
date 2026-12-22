# PranaGrid — Security, Privacy & Production Hardening Checklist

## Already Implemented (Phases 0–5)
- [x] Loopback-only (`127.0.0.1`) Docker port bindings in local dev Compose
- [x] Least-privilege per-service PostgreSQL users with `PUBLIC` connect revoked
- [x] Zero hardcoded passwords or API keys in source control (`.env` gitignored)
- [x] Stateless JWT authentication + RBAC across `allocation-service` and `realtime-hub`
- [x] Hospital-level tenant scoping on recipient/waitlist APIs and Socket.IO rooms (`room:hospital_*`, `room:ambulance_*`, `room:traffic_*`)
- [x] Mandatory human-approval gates (`PENDING_APPROVAL` / `AWAITING_HUMAN_APPROVAL`)
- [x] Append-only PostgreSQL trigger (`trg_audit_events_append_only`) + SHA-256 hash chain + Ed25519 checkpoints
- [x] Safe PWA service worker (`sw.js`) — caches static shell only, never `/api/` or patient payloads
- [x] CSV UTF-8 BOM sanitization, max-row cap (`5000`), PDF/image upload size caps, OCR access logging
- [x] Per-socket sliding-window rate limiting + event deduplication + idempotent DB consumer ledgers

## Required Before Any Real Clinical / Production Pilot
- [ ] **TLS everywhere:** Terminate TLS 1.3 for REST, gRPC, Socket.IO, PostgreSQL, Redis, Redpanda, and MongoDB.
- [ ] **Secrets management:** Replace `.env` with Vault / cloud KMS / Kubernetes External Secrets.
- [ ] **Persistent Ed25519 checkpoint key:** Supply KMS-managed `AUDIT_ED25519_PRIVATE_KEY_BASE64` + public key (no ephemeral startup keys).
- [ ] **Official regulatory review:** Obtain legal/clinical approval against applicable Indian transplant & data protection laws (NOTTO/ROTTO protocols, DPDP Act).
- [ ] **Validated clinical models:** Replace `DEV_DEMO_POLICY:v1`, `UNVALIDATED_SYNTHETIC_DEMO` viability profiles, and `SYNTHETIC_DEMO_SOP` documents.
- [ ] **OpenTelemetry distributed tracing:** Attach OTel collector (OTLP exporter) alongside Prometheus/Grafana using existing `correlation_id` headers.
- [ ] **Encrypted backups & DR drills:** Automated encrypted PostgreSQL/TimescaleDB/MongoDB backups with scheduled restore verification.
- [ ] **Load & chaos testing:** Run k6/Locust load tests against multi-replica deployments and verify consumer-lag alerting.
