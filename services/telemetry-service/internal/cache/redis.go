package cache

import (
	"context"
	"encoding/json"
	"fmt"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/redis/go-redis/v9"
)

type LiveStateCache interface {
	UpdateCaseState(ctx context.Context, pt domain.TelemetryPoint, tc domain.TransportCase, v domain.ViabilityAssessment) error
	MarkSensorOffline(ctx context.Context, caseID string, at time.Time) error
	GetLatestTelemetry(ctx context.Context, caseID string) (*domain.TelemetryPoint, error)
	GetViability(ctx context.Context, caseID string) (*domain.ViabilityAssessment, error)
	GetTransportStatus(ctx context.Context, caseID string) (*domain.TransportStatus, error)
	Close() error
}

type RedisCache struct {
	client *redis.Client
	ttl    time.Duration
}

func NewRedisCache(ctx context.Context, addr, password string, ttl time.Duration) (*RedisCache, error) {
	c := redis.NewClient(&redis.Options{
		Addr:     addr,
		Password: password,
		DB:       0,
	})
	if err := c.Ping(ctx).Err(); err != nil {
		_ = c.Close()
		return nil, fmt.Errorf("ping redis %s: %w", addr, err)
	}
	return &RedisCache{client: c, ttl: ttl}, nil
}

func (r *RedisCache) UpdateCaseState(ctx context.Context, pt domain.TelemetryPoint, tc domain.TransportCase, v domain.ViabilityAssessment) error {
	ptJSON, err := json.Marshal(pt)
	if err != nil {
		return err
	}
	vJSON, err := json.Marshal(v)
	if err != nil {
		return err
	}
	status := domain.TransportStatus{
		CaseID:          tc.CaseID,
		AmbulanceID:     tc.AmbulanceID,
		ProductType:     tc.ProductType,
		Status:          tc.Status,
		SensorOnline:    tc.SensorOnline,
		BreachActive:    tc.BreachActive,
		LastTelemetryAt: tc.LastTelemetryAt,
		Latest:          &pt,
		Viability:       &v,
	}
	statusJSON, err := json.Marshal(status)
	if err != nil {
		return err
	}

	pipe := r.client.TxPipeline()
	pipe.Set(ctx, latestKey(tc.CaseID), ptJSON, r.ttl)
	pipe.Set(ctx, viabilityKey(tc.CaseID), vJSON, r.ttl)
	pipe.Set(ctx, statusKey(tc.CaseID), statusJSON, r.ttl)
	pipe.HSet(ctx, summaryKey(tc.CaseID),
		"ambulance_id", tc.AmbulanceID,
		"product_type", tc.ProductType,
		"latitude", pt.Latitude,
		"longitude", pt.Longitude,
		"temperature_c", pt.TemperatureC,
		"breach_active", tc.BreachActive,
		"sensor_online", tc.SensorOnline,
		"last_telemetry_at", tc.LastTelemetryAt.UTC().Format(time.RFC3339Nano),
		"case_status", tc.Status,
	)
	pipe.Expire(ctx, summaryKey(tc.CaseID), r.ttl)
	_, err = pipe.Exec(ctx)
	return err
}

func (r *RedisCache) MarkSensorOffline(ctx context.Context, caseID string, at time.Time) error {
	status, err := r.GetTransportStatus(ctx, caseID)
	if err != nil || status == nil {
		return err
	}
	status.SensorOnline = false
	b, err := json.Marshal(status)
	if err != nil {
		return err
	}
	pipe := r.client.TxPipeline()
	pipe.Set(ctx, statusKey(caseID), b, r.ttl)
	pipe.HSet(ctx, summaryKey(caseID), "sensor_online", false, "offline_detected_at", at.UTC().Format(time.RFC3339Nano))
	_, err = pipe.Exec(ctx)
	return err
}

func (r *RedisCache) GetLatestTelemetry(ctx context.Context, caseID string) (*domain.TelemetryPoint, error) {
	b, err := r.client.Get(ctx, latestKey(caseID)).Bytes()
	if err == redis.Nil {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	var pt domain.TelemetryPoint
	if err := json.Unmarshal(b, &pt); err != nil {
		return nil, err
	}
	return &pt, nil
}

func (r *RedisCache) GetViability(ctx context.Context, caseID string) (*domain.ViabilityAssessment, error) {
	b, err := r.client.Get(ctx, viabilityKey(caseID)).Bytes()
	if err == redis.Nil {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	var v domain.ViabilityAssessment
	if err := json.Unmarshal(b, &v); err != nil {
		return nil, err
	}
	return &v, nil
}

func (r *RedisCache) GetTransportStatus(ctx context.Context, caseID string) (*domain.TransportStatus, error) {
	b, err := r.client.Get(ctx, statusKey(caseID)).Bytes()
	if err == redis.Nil {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	var s domain.TransportStatus
	if err := json.Unmarshal(b, &s); err != nil {
		return nil, err
	}
	return &s, nil
}

func (r *RedisCache) Close() error {
	return r.client.Close()
}

func latestKey(caseID string) string    { return "pranagrid:telemetry:latest:" + caseID }
func viabilityKey(caseID string) string { return "pranagrid:telemetry:viability:" + caseID }
func statusKey(caseID string) string    { return "pranagrid:telemetry:status:" + caseID }
func summaryKey(caseID string) string   { return "pranagrid:telemetry:live:" + caseID }
