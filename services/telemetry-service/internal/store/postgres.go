package store

import (
	"context"
	"errors"
	"fmt"
	"os"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

type Store interface {
	IsDuplicate(ctx context.Context, eventID string) (bool, error)
	MarkProcessed(ctx context.Context, eventID string, at time.Time) error
	GetOrInitCase(ctx context.Context, caseID, ambulanceID, productType string, recordedAt time.Time, etaMin, opWindowMin float64) (domain.TransportCase, error)
	SaveReadingAndCase(ctx context.Context, pt domain.TelemetryPoint, tc domain.TransportCase) error
	SaveAlert(ctx context.Context, alert domain.AlertRecord) error
	GetCase(ctx context.Context, caseID string) (domain.TransportCase, error)
	GetLatestReading(ctx context.Context, caseID string) (domain.TelemetryPoint, error)
	ListActiveOnlineCases(ctx context.Context) ([]domain.TransportCase, error)
	MarkSensorOffline(ctx context.Context, caseID string, at time.Time) error
	Close()
}

type PostgresStore struct {
	pool *pgxpool.Pool
}

func NewPostgresStore(ctx context.Context, dsn, migrationPath string) (*PostgresStore, error) {
	poolCfg, err := pgxpool.ParseConfig(dsn)
	if err != nil {
		return nil, fmt.Errorf("parse postgres DSN: %w", err)
	}
	poolCfg.MaxConns = 10
	poolCfg.MinConns = 2

	pool, err := pgxpool.NewWithConfig(ctx, poolCfg)
	if err != nil {
		return nil, fmt.Errorf("connect postgres: %w", err)
	}
	if err := pool.Ping(ctx); err != nil {
		pool.Close()
		return nil, fmt.Errorf("ping postgres: %w", err)
	}
	s := &PostgresStore{pool: pool}
	if migrationPath != "" {
		if err := s.applyMigration(ctx, migrationPath); err != nil {
			pool.Close()
			return nil, err
		}
	}
	return s, nil
}

func (s *PostgresStore) applyMigration(ctx context.Context, path string) error {
	sqlBytes, err := os.ReadFile(path)
	if err != nil {
		return fmt.Errorf("read migration %s: %w", path, err)
	}
	if _, err := s.pool.Exec(ctx, string(sqlBytes)); err != nil {
		return fmt.Errorf("apply migration %s: %w", path, err)
	}
	return nil
}

func (s *PostgresStore) IsDuplicate(ctx context.Context, eventID string) (bool, error) {
	var exists bool
	err := s.pool.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM processed_events WHERE event_id = $1)`, eventID).Scan(&exists)
	return exists, err
}

func (s *PostgresStore) MarkProcessed(ctx context.Context, eventID string, at time.Time) error {
	_, err := s.pool.Exec(ctx,
		`INSERT INTO processed_events (event_id, processed_at) VALUES ($1, $2) ON CONFLICT (event_id) DO NOTHING`,
		eventID, at.UTC())
	return err
}

func (s *PostgresStore) GetOrInitCase(ctx context.Context, caseID, ambulanceID, productType string, recordedAt time.Time, etaMin, opWindowMin float64) (domain.TransportCase, error) {
	var tc domain.TransportCase
	err := s.pool.QueryRow(ctx, `
		SELECT case_id, ambulance_id, product_type, status, started_at, operational_deadline_at,
		       estimated_eta_minutes, cumulative_excursion_seconds, breach_active, sensor_online,
		       COALESCE(last_telemetry_at, started_at), updated_at
		FROM transport_cases WHERE case_id = $1`, caseID).Scan(
		&tc.CaseID, &tc.AmbulanceID, &tc.ProductType, &tc.Status, &tc.StartedAt, &tc.OperationalDeadlineAt,
		&tc.EstimatedETAMinutes, &tc.CumulativeExcursionSeconds, &tc.BreachActive, &tc.SensorOnline,
		&tc.LastTelemetryAt, &tc.UpdatedAt,
	)
	if err == nil {
		if etaMin > 0 {
			tc.EstimatedETAMinutes = etaMin
		}
		return tc, nil
	}
	if !errors.Is(err, pgx.ErrNoRows) {
		return tc, err
	}

	windowMin := opWindowMin
	if windowMin <= 0 {
		windowMin = 240
	}
	deadline := recordedAt.UTC().Add(time.Duration(windowMin * float64(time.Minute)))
	tc = domain.TransportCase{
		CaseID:                caseID,
		AmbulanceID:           ambulanceID,
		ProductType:           productType,
		Status:                "IN_TRANSIT",
		StartedAt:             recordedAt.UTC(),
		OperationalDeadlineAt: deadline,
		EstimatedETAMinutes:   etaMin,
		SensorOnline:          true,
		LastTelemetryAt:       recordedAt.UTC(),
		UpdatedAt:             time.Now().UTC(),
	}
	_, err = s.pool.Exec(ctx, `
		INSERT INTO transport_cases (
			case_id, ambulance_id, product_type, status, started_at, operational_deadline_at,
			estimated_eta_minutes, cumulative_excursion_seconds, breach_active, sensor_online,
			last_telemetry_at, updated_at
		) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12)
		ON CONFLICT (case_id) DO NOTHING`,
		tc.CaseID, tc.AmbulanceID, tc.ProductType, tc.Status, tc.StartedAt, tc.OperationalDeadlineAt,
		tc.EstimatedETAMinutes, tc.CumulativeExcursionSeconds, tc.BreachActive, tc.SensorOnline,
		tc.LastTelemetryAt, tc.UpdatedAt)
	return tc, err
}

func (s *PostgresStore) SaveReadingAndCase(ctx context.Context, pt domain.TelemetryPoint, tc domain.TransportCase) error {
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback(ctx) }()

	_, err = tx.Exec(ctx, `
		INSERT INTO telemetry_readings (
			recorded_at, event_id, case_id, ambulance_id, product_type,
			latitude, longitude, speed_kmph, temperature_c, shock_g, humidity_pct,
			sensor_health, delayed, received_at
		) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14)
		ON CONFLICT (recorded_at, event_id) DO NOTHING`,
		pt.RecordedAt, pt.EventID, pt.CaseID, pt.AmbulanceID, pt.ProductType,
		pt.Latitude, pt.Longitude, pt.SpeedKmph, pt.TemperatureC, pt.ShockG, pt.HumidityPct,
		pt.SensorHealth, pt.Delayed, pt.ReceivedAt)
	if err != nil {
		return err
	}

	_, err = tx.Exec(ctx, `
		UPDATE transport_cases
		SET estimated_eta_minutes = $2,
		    cumulative_excursion_seconds = $3,
		    breach_active = $4,
		    sensor_online = $5,
		    last_telemetry_at = GREATEST(COALESCE(last_telemetry_at, $6), $6),
		    updated_at = $7
		WHERE case_id = $1`,
		tc.CaseID, tc.EstimatedETAMinutes, tc.CumulativeExcursionSeconds,
		tc.BreachActive, tc.SensorOnline, tc.LastTelemetryAt, tc.UpdatedAt)
	if err != nil {
		return err
	}

	_, err = tx.Exec(ctx,
		`INSERT INTO processed_events (event_id, processed_at) VALUES ($1, $2) ON CONFLICT (event_id) DO NOTHING`,
		pt.EventID, pt.ReceivedAt)
	if err != nil {
		return err
	}

	return tx.Commit(ctx)
}

func (s *PostgresStore) SaveAlert(ctx context.Context, alert domain.AlertRecord) error {
	_, err := s.pool.Exec(ctx, `
		INSERT INTO telemetry_alerts (id, case_id, ambulance_id, alert_type, severity, message, temperature_c, shock_g, occurred_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)`,
		alert.ID, alert.CaseID, alert.AmbulanceID, alert.AlertType, alert.Severity,
		alert.Message, alert.TemperatureC, alert.ShockG, alert.OccurredAt)
	return err
}

func (s *PostgresStore) GetCase(ctx context.Context, caseID string) (domain.TransportCase, error) {
	var tc domain.TransportCase
	err := s.pool.QueryRow(ctx, `
		SELECT case_id, ambulance_id, product_type, status, started_at, operational_deadline_at,
		       estimated_eta_minutes, cumulative_excursion_seconds, breach_active, sensor_online,
		       COALESCE(last_telemetry_at, started_at), updated_at
		FROM transport_cases WHERE case_id = $1`, caseID).Scan(
		&tc.CaseID, &tc.AmbulanceID, &tc.ProductType, &tc.Status, &tc.StartedAt, &tc.OperationalDeadlineAt,
		&tc.EstimatedETAMinutes, &tc.CumulativeExcursionSeconds, &tc.BreachActive, &tc.SensorOnline,
		&tc.LastTelemetryAt, &tc.UpdatedAt,
	)
	return tc, err
}

func (s *PostgresStore) GetLatestReading(ctx context.Context, caseID string) (domain.TelemetryPoint, error) {
	var pt domain.TelemetryPoint
	err := s.pool.QueryRow(ctx, `
		SELECT event_id, case_id, ambulance_id, product_type, latitude, longitude,
		       speed_kmph, temperature_c, shock_g, humidity_pct, sensor_health, delayed,
		       recorded_at, received_at
		FROM telemetry_readings
		WHERE case_id = $1
		ORDER BY recorded_at DESC
		LIMIT 1`, caseID).Scan(
		&pt.EventID, &pt.CaseID, &pt.AmbulanceID, &pt.ProductType, &pt.Latitude, &pt.Longitude,
		&pt.SpeedKmph, &pt.TemperatureC, &pt.ShockG, &pt.HumidityPct, &pt.SensorHealth, &pt.Delayed,
		&pt.RecordedAt, &pt.ReceivedAt,
	)
	return pt, err
}

func (s *PostgresStore) ListActiveOnlineCases(ctx context.Context) ([]domain.TransportCase, error) {
	rows, err := s.pool.Query(ctx, `
		SELECT case_id, ambulance_id, product_type, status, started_at, operational_deadline_at,
		       estimated_eta_minutes, cumulative_excursion_seconds, breach_active, sensor_online,
		       COALESCE(last_telemetry_at, started_at), updated_at
		FROM transport_cases
		WHERE status = 'IN_TRANSIT' AND sensor_online = TRUE`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var out []domain.TransportCase
	for rows.Next() {
		var tc domain.TransportCase
		if err := rows.Scan(
			&tc.CaseID, &tc.AmbulanceID, &tc.ProductType, &tc.Status, &tc.StartedAt, &tc.OperationalDeadlineAt,
			&tc.EstimatedETAMinutes, &tc.CumulativeExcursionSeconds, &tc.BreachActive, &tc.SensorOnline,
			&tc.LastTelemetryAt, &tc.UpdatedAt,
		); err != nil {
			return nil, err
		}
		out = append(out, tc)
	}
	return out, rows.Err()
}

func (s *PostgresStore) MarkSensorOffline(ctx context.Context, caseID string, at time.Time) error {
	_, err := s.pool.Exec(ctx,
		`UPDATE transport_cases SET sensor_online = FALSE, updated_at = $2 WHERE case_id = $1`,
		caseID, at.UTC())
	return err
}

func (s *PostgresStore) Close() {
	s.pool.Close()
}
