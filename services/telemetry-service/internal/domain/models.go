package domain

import "time"

// EventEnvelope matches contracts/events/envelope.schema.json.
type EventEnvelope struct {
	EventID       string         `json:"event_id"`
	EventType     string         `json:"event_type"`
	EventVersion  int            `json:"event_version"`
	OccurredAt    time.Time      `json:"occurred_at"`
	Producer      string         `json:"producer"`
	CorrelationID string         `json:"correlation_id"`
	CaseID        string         `json:"case_id,omitempty"`
	CausationID   string         `json:"causation_id,omitempty"`
	Payload       map[string]any `json:"payload"`
}

// RawTelemetryPayload is carried inside telemetry.raw envelopes.
type RawTelemetryPayload struct {
	AmbulanceID        string  `json:"ambulance_id"`
	ProductType        string  `json:"product_type"`
	Latitude           float64 `json:"latitude"`
	Longitude          float64 `json:"longitude"`
	SpeedKmph          float64 `json:"speed_kmph"`
	TemperatureC       float64 `json:"temperature_c"`
	ShockG             float64 `json:"shock_g"`
	HumidityPct        float64 `json:"humidity_pct"`
	SensorHealth       string  `json:"sensor_health"`
	TransportETAMin    float64 `json:"transport_eta_minutes"`
	OperationalWindowM float64 `json:"operational_deadline_minutes"`
	RecordedAt         string  `json:"recorded_at"`
}

// TelemetryPoint is the validated, normalized time-series observation.
type TelemetryPoint struct {
	EventID      string    `json:"event_id"`
	CaseID       string    `json:"case_id"`
	AmbulanceID  string    `json:"ambulance_id"`
	ProductType  string    `json:"product_type"`
	Latitude     float64   `json:"latitude"`
	Longitude    float64   `json:"longitude"`
	SpeedKmph    float64   `json:"speed_kmph"`
	TemperatureC float64   `json:"temperature_c"`
	ShockG       float64   `json:"shock_g"`
	HumidityPct  float64   `json:"humidity_pct"`
	SensorHealth string    `json:"sensor_health"`
	Delayed      bool      `json:"delayed"`
	RecordedAt   time.Time `json:"recorded_at"`
	ReceivedAt   time.Time `json:"received_at"`
}

// TransportCase tracks aggregate live transport state.
type TransportCase struct {
	CaseID                     string    `json:"case_id"`
	AmbulanceID                string    `json:"ambulance_id"`
	ProductType                string    `json:"product_type"`
	Status                     string    `json:"status"`
	StartedAt                  time.Time `json:"started_at"`
	OperationalDeadlineAt      time.Time `json:"operational_deadline_at"`
	EstimatedETAMinutes        float64   `json:"estimated_eta_minutes"`
	CumulativeExcursionSeconds float64   `json:"cumulative_excursion_seconds"`
	BreachActive               bool      `json:"breach_active"`
	SensorOnline               bool      `json:"sensor_online"`
	LastTelemetryAt            time.Time `json:"last_telemetry_at"`
	UpdatedAt                  time.Time `json:"updated_at"`
}

// ViabilityAssessment explicitly separates clinical viability, storage compliance,
// transport ETA, and remaining operational deadline window.
type ViabilityAssessment struct {
	CaseID                              string    `json:"case_id"`
	ProductType                         string    `json:"product_type"`
	ModelValidationStatus               string    `json:"model_validation_status"`
	ClinicalViabilityStatus             string    `json:"clinical_viability_status"`
	StorageComplianceStatus             string    `json:"storage_compliance_status"`
	BreachActive                        bool      `json:"breach_active"`
	BreachReasons                       []string  `json:"breach_reasons,omitempty"`
	CumulativeExcursionSeconds          float64   `json:"cumulative_excursion_seconds"`
	TransportETAMinutes                 float64   `json:"transport_eta_minutes"`
	OperationalDeadlineRemainingMinutes float64   `json:"operational_deadline_remaining_minutes"`
	EstimatedRemainingWindowMinutes     float64   `json:"estimated_remaining_window_minutes"`
	UncertaintyMinutes                  float64   `json:"uncertainty_minutes"`
	ModelLimitations                    string    `json:"model_limitations"`
	EvaluatedAt                         time.Time `json:"evaluated_at"`
}

type TransportStatus struct {
	CaseID          string               `json:"case_id"`
	AmbulanceID     string               `json:"ambulance_id"`
	ProductType     string               `json:"product_type"`
	Status          string               `json:"status"`
	SensorOnline    bool                 `json:"sensor_online"`
	BreachActive    bool                 `json:"breach_active"`
	LastTelemetryAt time.Time            `json:"last_telemetry_at"`
	Latest          *TelemetryPoint      `json:"latest,omitempty"`
	Viability       *ViabilityAssessment `json:"viability,omitempty"`
}

type AlertRecord struct {
	ID           string    `json:"id"`
	CaseID       string    `json:"case_id"`
	AmbulanceID  string    `json:"ambulance_id"`
	AlertType    string    `json:"alert_type"`
	Severity     string    `json:"severity"`
	Message      string    `json:"message"`
	TemperatureC float64   `json:"temperature_c"`
	ShockG       float64   `json:"shock_g"`
	OccurredAt   time.Time `json:"occurred_at"`
}
