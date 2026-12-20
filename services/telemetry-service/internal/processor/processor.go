package processor

import (
	"context"
	"log/slog"
	"sync/atomic"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/broker"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/cache"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/store"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/validator"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/viability"
	"github.com/google/uuid"
)

type SubscriberFunc func(pt domain.TelemetryPoint)

type Topics struct {
	RawDLQ    string
	Updated   string
	Breach    string
	Viability string
}

type Metrics struct {
	IngestedTotal   atomic.Int64
	RejectedTotal   atomic.Int64
	DuplicatesTotal atomic.Int64
	DelayedTotal    atomic.Int64
	BreachesTotal   atomic.Int64
}

type Processor struct {
	store            store.Store
	cache            cache.LiveStateCache
	publisher        broker.Publisher
	engine           *viability.Engine
	topics           Topics
	delayedThreshold time.Duration
	onPoint          SubscriberFunc
	logger           *slog.Logger
	Metrics          Metrics
}

func NewProcessor(
	s store.Store,
	c cache.LiveStateCache,
	p broker.Publisher,
	e *viability.Engine,
	topics Topics,
	delayedThreshold time.Duration,
	onPoint SubscriberFunc,
	logger *slog.Logger,
) *Processor {
	return &Processor{
		store:            s,
		cache:            c,
		publisher:        p,
		engine:           e,
		topics:           topics,
		delayedThreshold: delayedThreshold,
		onPoint:          onPoint,
		logger:           logger,
	}
}

// ProcessMessage handles a single telemetry.raw message idempotently.
// Invalid payloads are routed to the DLQ without stalling the consumer loop.
func (p *Processor) ProcessMessage(ctx context.Context, raw []byte) error {
	now := time.Now().UTC()
	env, pt, payload, err := validator.ParseAndValidate(raw, now, p.delayedThreshold)
	if err != nil {
		p.Metrics.RejectedTotal.Add(1)
		p.logger.Warn("rejected malformed telemetry message", "error", err.Error())
		if p.topics.RawDLQ != "" {
			_ = p.publisher.PublishRaw(ctx, p.topics.RawDLQ, "malformed", raw)
		}
		return nil
	}

	dup, err := p.store.IsDuplicate(ctx, pt.EventID)
	if err != nil {
		return err
	}
	if dup {
		p.Metrics.DuplicatesTotal.Add(1)
		p.logger.Debug("skipping duplicate telemetry event", "event_id", pt.EventID, "case_id", pt.CaseID)
		return nil
	}

	if pt.Delayed {
		p.Metrics.DelayedTotal.Add(1)
	}

	tc, err := p.store.GetOrInitCase(ctx, pt.CaseID, pt.AmbulanceID, pt.ProductType, pt.RecordedAt, payload.TransportETAMin, payload.OperationalWindowM)
	if err != nil {
		return err
	}

	// Track cumulative excursion duration across consecutive readings (bounded delta)
	prevTs := tc.LastTelemetryAt
	deltaSec := 0.0
	if !prevTs.IsZero() && pt.RecordedAt.After(prevTs) {
		delta := pt.RecordedAt.Sub(prevTs).Seconds()
		if delta > 0 && delta <= 60 {
			deltaSec = delta
		}
	}

	// Evaluate once to check breach status, then recompute if cumulative excursion grew
	assessment, breach, reasons := p.engine.Evaluate(pt, tc, now)
	if breach {
		if deltaSec == 0 {
			deltaSec = 1.0
		}
		tc.CumulativeExcursionSeconds += deltaSec
		assessment, breach, reasons = p.engine.Evaluate(pt, tc, now)
	}
	tc.BreachActive = breach
	tc.SensorOnline = true
	if pt.RecordedAt.After(tc.LastTelemetryAt) {
		tc.LastTelemetryAt = pt.RecordedAt
	}
	tc.UpdatedAt = now

	if err := p.store.SaveReadingAndCase(ctx, pt, tc); err != nil {
		return err
	}
	if err := p.cache.UpdateCaseState(ctx, pt, tc, assessment); err != nil {
		p.logger.Warn("failed updating redis live state", "case_id", pt.CaseID, "error", err.Error())
	}

	p.Metrics.IngestedTotal.Add(1)
	corrID := env.CorrelationID
	if corrID == "" {
		corrID = uuid.NewString()
	}

	// Publish telemetry.updated
	_ = p.publisher.Publish(ctx, p.topics.Updated, pt.CaseID, domain.EventEnvelope{
		EventID:       uuid.NewString(),
		EventType:     "telemetry.updated",
		EventVersion:  1,
		OccurredAt:    now,
		Producer:      "telemetry-service",
		CorrelationID: corrID,
		CaseID:        pt.CaseID,
		CausationID:   pt.EventID,
		Payload: map[string]any{
			"telemetry": pt,
			"viability": assessment,
		},
	})

	// Publish telemetry.breach & persist alert when storage compliance fails
	if breach {
		p.Metrics.BreachesTotal.Add(1)
		alert := domain.AlertRecord{
			ID:           uuid.NewString(),
			CaseID:       pt.CaseID,
			AmbulanceID:  pt.AmbulanceID,
			AlertType:    "TELEMETRY_BREACH",
			Severity:     "HIGH",
			Message:      "Storage/handling excursion detected",
			TemperatureC: pt.TemperatureC,
			ShockG:       pt.ShockG,
			OccurredAt:   now,
		}
		if len(reasons) > 0 {
			alert.Message = reasons[0]
		}
		_ = p.store.SaveAlert(ctx, alert)
		_ = p.publisher.Publish(ctx, p.topics.Breach, pt.CaseID, domain.EventEnvelope{
			EventID:       uuid.NewString(),
			EventType:     "telemetry.breach",
			EventVersion:  1,
			OccurredAt:    now,
			Producer:      "telemetry-service",
			CorrelationID: corrID,
			CaseID:        pt.CaseID,
			CausationID:   pt.EventID,
			Payload: map[string]any{
				"alert":         alert,
				"reasons":       reasons,
				"temperature_c": pt.TemperatureC,
				"shock_g":       pt.ShockG,
				"product_type":  pt.ProductType,
				"ambulance_id":  pt.AmbulanceID,
			},
		})
	}

	// Publish viability.warning when unvalidated demo window nears/falls below ETA or breach active
	if breach || assessment.EstimatedRemainingWindowMinutes <= assessment.TransportETAMinutes+assessment.UncertaintyMinutes {
		_ = p.publisher.Publish(ctx, p.topics.Viability, pt.CaseID, domain.EventEnvelope{
			EventID:       uuid.NewString(),
			EventType:     "viability.warning",
			EventVersion:  1,
			OccurredAt:    now,
			Producer:      "telemetry-service",
			CorrelationID: corrID,
			CaseID:        pt.CaseID,
			CausationID:   pt.EventID,
			Payload: map[string]any{
				"assessment": assessment,
			},
		})
	}

	if p.onPoint != nil {
		p.onPoint(pt)
	}
	return nil
}
