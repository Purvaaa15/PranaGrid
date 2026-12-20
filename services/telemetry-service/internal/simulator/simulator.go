package simulator

import (
	"math"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/google/uuid"
)

type Scenario struct {
	CaseID          string
	AmbulanceID     string
	ProductType     string
	StartLat        float64
	StartLon        float64
	LatStep         float64
	LonStep         float64
	BaseTempC       float64
	BreachAtTick    int // <= 0 means no breach
	BreachTempC     float64
	ShockAtTick     int // <= 0 means no shock spike
	DropoutFromTick int // <= 0 means no sensor dropout
	DropoutToTick   int
	ETAMinutes      float64
	OpWindowMinutes float64
}

func DefaultScenarios() []Scenario {
	return []Scenario{
		{
			CaseID: "SIM-CASE-NORMAL-01", AmbulanceID: "AMB-DEL-101", ProductType: "KIDNEY",
			StartLat: 28.5672, StartLon: 77.2100, LatStep: 0.0005, LonStep: 0.0004,
			BaseTempC: 4.0, ETAMinutes: 35, OpWindowMinutes: 480,
		},
		{
			CaseID: "SIM-CASE-BREACH-02", AmbulanceID: "AMB-DEL-102", ProductType: "HEART",
			StartLat: 28.6139, StartLon: 77.2090, LatStep: 0.0004, LonStep: -0.0003,
			BaseTempC: 4.2, BreachAtTick: 3, BreachTempC: 11.4, ShockAtTick: 5,
			ETAMinutes: 45, OpWindowMinutes: 240,
		},
		{
			CaseID: "SIM-CASE-BLOOD-03", AmbulanceID: "AMB-MUM-201", ProductType: "BLOOD_PACKED_RBC",
			StartLat: 19.0760, StartLon: 72.8777, LatStep: 0.0003, LonStep: 0.0002,
			BaseTempC: 3.5, DropoutFromTick: 4, DropoutToTick: 25,
			ETAMinutes: 25, OpWindowMinutes: 360,
		},
	}
}

// BuildEnvelope produces a 1 Hz telemetry.raw event envelope; returns ok=false during sensor dropout.
func BuildEnvelope(sc Scenario, tick int, now time.Time) (domain.EventEnvelope, bool) {
	if sc.DropoutFromTick > 0 && tick >= sc.DropoutFromTick && tick <= sc.DropoutToTick {
		return domain.EventEnvelope{}, false
	}

	temp := sc.BaseTempC + 0.15*math.Sin(float64(tick)/3.0)
	health := "OK"
	if sc.BreachAtTick > 0 && tick >= sc.BreachAtTick {
		temp = sc.BreachTempC + 0.2*math.Sin(float64(tick))
		health = "DEGRADED"
	}
	shock := 0.35 + 0.1*math.Abs(math.Cos(float64(tick)))
	if sc.ShockAtTick > 0 && tick == sc.ShockAtTick {
		shock = 6.2
	}
	eta := sc.ETAMinutes - float64(tick)/60.0
	if eta < 1 {
		eta = 1
	}

	nowUTC := now.UTC()
	env := domain.EventEnvelope{
		EventID:       uuid.NewString(),
		EventType:     "telemetry.raw",
		EventVersion:  1,
		OccurredAt:    nowUTC,
		Producer:      "iot-simulator",
		CorrelationID: uuid.NewString(),
		CaseID:        sc.CaseID,
		Payload: map[string]any{
			"ambulance_id":                 sc.AmbulanceID,
			"product_type":                 sc.ProductType,
			"latitude":                     sc.StartLat + float64(tick)*sc.LatStep,
			"longitude":                    sc.StartLon + float64(tick)*sc.LonStep,
			"speed_kmph":                   52.0 + 5.0*math.Sin(float64(tick)/4.0),
			"temperature_c":                math.Round(temp*100) / 100,
			"shock_g":                      math.Round(shock*100) / 100,
			"humidity_pct":                 65.0,
			"sensor_health":                health,
			"transport_eta_minutes":        math.Round(eta*10) / 10,
			"operational_deadline_minutes": sc.OpWindowMinutes,
			"recorded_at":                  nowUTC.Format(time.RFC3339Nano),
		},
	}
	return env, true
}
