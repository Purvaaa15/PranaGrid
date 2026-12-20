package processor

import (
	"context"
	"encoding/json"
	"io"
	"log/slog"
	"testing"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/viability"
	"github.com/google/uuid"
)

type fakeStore struct {
	seen   map[string]bool
	cases  map[string]domain.TransportCase
	alerts []domain.AlertRecord
}

func (f *fakeStore) IsDuplicate(_ context.Context, id string) (bool, error) { return f.seen[id], nil }
func (f *fakeStore) MarkProcessed(_ context.Context, id string, _ time.Time) error {
	f.seen[id] = true
	return nil
}
func (f *fakeStore) GetOrInitCase(_ context.Context, cid, aid, prod string, ts time.Time, eta, win float64) (domain.TransportCase, error) {
	if tc, ok := f.cases[cid]; ok {
		return tc, nil
	}
	if win <= 0 {
		win = 240
	}
	tc := domain.TransportCase{
		CaseID: cid, AmbulanceID: aid, ProductType: prod, Status: "IN_TRANSIT",
		StartedAt: ts, OperationalDeadlineAt: ts.Add(time.Duration(win) * time.Minute),
		EstimatedETAMinutes: eta, SensorOnline: true, LastTelemetryAt: ts,
	}
	f.cases[cid] = tc
	return tc, nil
}
func (f *fakeStore) SaveReadingAndCase(_ context.Context, pt domain.TelemetryPoint, tc domain.TransportCase) error {
	f.seen[pt.EventID] = true
	f.cases[tc.CaseID] = tc
	return nil
}
func (f *fakeStore) SaveAlert(_ context.Context, a domain.AlertRecord) error {
	f.alerts = append(f.alerts, a)
	return nil
}
func (f *fakeStore) GetCase(_ context.Context, cid string) (domain.TransportCase, error) {
	return f.cases[cid], nil
}
func (f *fakeStore) GetLatestReading(_ context.Context, _ string) (domain.TelemetryPoint, error) {
	return domain.TelemetryPoint{}, nil
}
func (f *fakeStore) ListActiveOnlineCases(_ context.Context) ([]domain.TransportCase, error) {
	return nil, nil
}
func (f *fakeStore) MarkSensorOffline(_ context.Context, _ string, _ time.Time) error { return nil }
func (f *fakeStore) Close()                                                           {}

type fakeCache struct{}

func (fakeCache) UpdateCaseState(context.Context, domain.TelemetryPoint, domain.TransportCase, domain.ViabilityAssessment) error {
	return nil
}
func (fakeCache) MarkSensorOffline(context.Context, string, time.Time) error { return nil }
func (fakeCache) GetLatestTelemetry(context.Context, string) (*domain.TelemetryPoint, error) {
	return nil, nil
}
func (fakeCache) GetViability(context.Context, string) (*domain.ViabilityAssessment, error) {
	return nil, nil
}
func (fakeCache) GetTransportStatus(context.Context, string) (*domain.TransportStatus, error) {
	return nil, nil
}
func (fakeCache) Close() error { return nil }

type fakePublisher struct {
	topics []string
	dlq    int
}

func (p *fakePublisher) Publish(_ context.Context, topic, _ string, _ domain.EventEnvelope) error {
	p.topics = append(p.topics, topic)
	return nil
}
func (p *fakePublisher) PublishRaw(_ context.Context, _ string, _ string, _ []byte) error {
	p.dlq++
	return nil
}
func (p *fakePublisher) Close() error { return nil }

func TestProcessor_DedupBreachAndDLQ(t *testing.T) {
	fs := &fakeStore{seen: map[string]bool{}, cases: map[string]domain.TransportCase{}}
	fp := &fakePublisher{}
	logger := slog.New(slog.NewTextHandler(io.Discard, nil))
	proc := NewProcessor(fs, fakeCache{}, fp, viability.NewEngine(),
		Topics{RawDLQ: "telemetry.raw.dlq", Updated: "telemetry.updated", Breach: "telemetry.breach", Viability: "viability.warning"},
		10*time.Second, nil, logger)

	// 1. Malformed message -> DLQ
	if err := proc.ProcessMessage(context.Background(), []byte(`{bad`)); err != nil {
		t.Fatal(err)
	}
	if fp.dlq != 1 || proc.Metrics.RejectedTotal.Load() != 1 {
		t.Fatalf("expected 1 DLQ rejection")
	}

	// 2. Breach message -> persists, emits updated + breach + viability.warning
	evtID := uuid.NewString()
	now := time.Now().UTC().Format(time.RFC3339Nano)
	raw, _ := json.Marshal(map[string]any{
		"event_id": evtID, "event_type": "telemetry.raw", "event_version": 1,
		"occurred_at": now, "producer": "iot-simulator", "correlation_id": uuid.NewString(),
		"case_id": "CASE-B1",
		"payload": map[string]any{
			"ambulance_id": "AMB-1", "product_type": "HEART", "latitude": 28.6, "longitude": 77.2,
			"speed_kmph": 50.0, "temperature_c": 12.5, "shock_g": 0.5, "humidity_pct": 65.0,
			"sensor_health": "DEGRADED", "transport_eta_minutes": 30.0, "operational_deadline_minutes": 240.0,
			"recorded_at": now,
		},
	})
	if err := proc.ProcessMessage(context.Background(), raw); err != nil {
		t.Fatal(err)
	}
	if len(fs.alerts) != 1 || proc.Metrics.BreachesTotal.Load() != 1 {
		t.Fatalf("expected 1 breach alert")
	}
	if len(fp.topics) != 3 {
		t.Fatalf("expected updated + breach + viability.warning (3 events), got %v", fp.topics)
	}

	// 3. Duplicate replay -> skipped idempotently
	if err := proc.ProcessMessage(context.Background(), raw); err != nil {
		t.Fatal(err)
	}
	if proc.Metrics.DuplicatesTotal.Load() != 1 || proc.Metrics.IngestedTotal.Load() != 1 {
		t.Fatalf("expected duplicate to be skipped idempotently")
	}
}
