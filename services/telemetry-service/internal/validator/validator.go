package validator

import (
	"encoding/json"
	"fmt"
	"math"
	"strings"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/google/uuid"
)

var allowedProducts = map[string]bool{
	"KIDNEY":          true,
	"LIVER":           true,
	"HEART":           true,
	"LUNG":            true,
	"CORNEA":          true,
	"PANCREAS":        true,
	"BLOOD_PACKED_RBC": true,
	"BLOOD_PLATELETS": true,
}

var allowedHealth = map[string]bool{
	"OK":       true,
	"DEGRADED": true,
	"FAULT":    true,
}

// ParseAndValidate validates a raw JSON telemetry.raw message envelope and returns
// a normalized TelemetryPoint plus ETA / operational window metadata.
func ParseAndValidate(raw []byte, receivedAt time.Time, delayedThreshold time.Duration) (domain.EventEnvelope, domain.TelemetryPoint, domain.RawTelemetryPayload, error) {
	var env domain.EventEnvelope
	var payload domain.RawTelemetryPayload

	if err := json.Unmarshal(raw, &env); err != nil {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("invalid envelope JSON: %w", err)
	}
	if _, err := uuid.Parse(env.EventID); err != nil {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("invalid or missing event_id UUID: %w", err)
	}
	if strings.TrimSpace(env.CaseID) == "" {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("missing case_id")
	}
	if env.EventVersion < 1 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("invalid event_version: %d", env.EventVersion)
	}
	if env.Payload == nil {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("missing payload object")
	}

	payloadBytes, err := json.Marshal(env.Payload)
	if err != nil {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("failed to re-marshal payload: %w", err)
	}
	if err := json.Unmarshal(payloadBytes, &payload); err != nil {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("invalid telemetry payload structure: %w", err)
	}

	payload.AmbulanceID = strings.TrimSpace(payload.AmbulanceID)
	payload.ProductType = strings.ToUpper(strings.TrimSpace(payload.ProductType))
	payload.SensorHealth = strings.ToUpper(strings.TrimSpace(payload.SensorHealth))
	if payload.SensorHealth == "" {
		payload.SensorHealth = "OK"
	}

	if payload.AmbulanceID == "" {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("missing ambulance_id")
	}
	if !allowedProducts[payload.ProductType] {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("unsupported product_type: %s", payload.ProductType)
	}
	if !allowedHealth[payload.SensorHealth] {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("unsupported sensor_health: %s", payload.SensorHealth)
	}
	if math.IsNaN(payload.Latitude) || payload.Latitude < -90 || payload.Latitude > 90 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("latitude out of range [-90,90]: %v", payload.Latitude)
	}
	if math.IsNaN(payload.Longitude) || payload.Longitude < -180 || payload.Longitude > 180 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("longitude out of range [-180,180]: %v", payload.Longitude)
	}
	if math.IsNaN(payload.SpeedKmph) || payload.SpeedKmph < 0 || payload.SpeedKmph > 250 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("speed_kmph out of range [0,250]: %v", payload.SpeedKmph)
	}
	if math.IsNaN(payload.TemperatureC) || payload.TemperatureC < -50 || payload.TemperatureC > 80 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("temperature_c out of sensor bounds [-50,80]: %v", payload.TemperatureC)
	}
	if math.IsNaN(payload.ShockG) || payload.ShockG < 0 || payload.ShockG > 50 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("shock_g out of bounds [0,50]: %v", payload.ShockG)
	}
	if math.IsNaN(payload.HumidityPct) || payload.HumidityPct < 0 || payload.HumidityPct > 100 {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("humidity_pct out of range [0,100]: %v", payload.HumidityPct)
	}

	var recordedAt time.Time
	if strings.TrimSpace(payload.RecordedAt) != "" {
		recordedAt, err = time.Parse(time.RFC3339Nano, payload.RecordedAt)
		if err != nil {
			return env, domain.TelemetryPoint{}, payload, fmt.Errorf("invalid recorded_at timestamp: %w", err)
		}
	} else if !env.OccurredAt.IsZero() {
		recordedAt = env.OccurredAt
	} else {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("missing recorded_at and occurred_at")
	}

	recordedAt = recordedAt.UTC()
	receivedUTC := receivedAt.UTC()
	if recordedAt.After(receivedUTC.Add(5 * time.Minute)) {
		return env, domain.TelemetryPoint{}, payload, fmt.Errorf("recorded_at is unreasonably in the future: %s", recordedAt)
	}
	delayed := receivedUTC.Sub(recordedAt) > delayedThreshold

	pt := domain.TelemetryPoint{
		EventID:      env.EventID,
		CaseID:       strings.TrimSpace(env.CaseID),
		AmbulanceID:  payload.AmbulanceID,
		ProductType:  payload.ProductType,
		Latitude:     payload.Latitude,
		Longitude:    payload.Longitude,
		SpeedKmph:    payload.SpeedKmph,
		TemperatureC: payload.TemperatureC,
		ShockG:       payload.ShockG,
		HumidityPct:  payload.HumidityPct,
		SensorHealth: payload.SensorHealth,
		Delayed:      delayed,
		RecordedAt:   recordedAt,
		ReceivedAt:   receivedUTC,
	}
	return env, pt, payload, nil
}
