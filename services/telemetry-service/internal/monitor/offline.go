package monitor

import (
	"context"
	"log/slog"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/broker"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/cache"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/store"
	"github.com/google/uuid"
)

// OfflineMonitor scans active transport cases and publishes sensor.offline once per outage.
type OfflineMonitor struct {
	store     store.Store
	cache     cache.LiveStateCache
	publisher broker.Publisher
	topic     string
	timeout   time.Duration
	interval  time.Duration
	logger    *slog.Logger
}

func NewOfflineMonitor(s store.Store, c cache.LiveStateCache, p broker.Publisher, topic string, timeout, interval time.Duration, logger *slog.Logger) *OfflineMonitor {
	return &OfflineMonitor{
		store: s, cache: c, publisher: p, topic: topic, timeout: timeout, interval: interval, logger: logger,
	}
}

func (m *OfflineMonitor) Run(ctx context.Context) {
	ticker := time.NewTicker(m.interval)
	defer ticker.Stop()

	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			m.ScanOnce(ctx, time.Now().UTC())
		}
	}
}

func (m *OfflineMonitor) ScanOnce(ctx context.Context, now time.Time) {
	cases, err := m.store.ListActiveOnlineCases(ctx)
	if err != nil {
		m.logger.Warn("offline monitor query failed", "error", err.Error())
		return
	}
	for _, tc := range cases {
		if now.Sub(tc.LastTelemetryAt) > m.timeout {
			m.logger.Warn("sensor offline detected", "case_id", tc.CaseID, "ambulance_id", tc.AmbulanceID, "last_seen", tc.LastTelemetryAt)
			_ = m.store.MarkSensorOffline(ctx, tc.CaseID, now)
			_ = m.cache.MarkSensorOffline(ctx, tc.CaseID, now)
			_ = m.store.SaveAlert(ctx, domain.AlertRecord{
				ID:          uuid.NewString(),
				CaseID:      tc.CaseID,
				AmbulanceID: tc.AmbulanceID,
				AlertType:   "SENSOR_OFFLINE",
				Severity:    "HIGH",
				Message:     "No telemetry received within configured timeout",
				OccurredAt:  now,
			})
			_ = m.publisher.Publish(ctx, m.topic, tc.CaseID, domain.EventEnvelope{
				EventID:       uuid.NewString(),
				EventType:     "sensor.offline",
				EventVersion:  1,
				OccurredAt:    now,
				Producer:      "telemetry-service",
				CorrelationID: uuid.NewString(),
				CaseID:        tc.CaseID,
				Payload: map[string]any{
					"ambulance_id":      tc.AmbulanceID,
					"last_telemetry_at": tc.LastTelemetryAt.UTC().Format(time.RFC3339Nano),
					"timeout_seconds":   m.timeout.Seconds(),
				},
			})
		}
	}
}
