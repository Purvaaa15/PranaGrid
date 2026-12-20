package viability

import (
	"testing"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
)

func TestEngine_DistinguishesProductsAndExcursions(t *testing.T) {
	eng := NewEngine()
	now := time.Date(2026, 12, 20, 12, 30, 0, 0, time.UTC)

	tc := domain.TransportCase{
		CaseID:                "CASE-H1",
		AmbulanceID:           "AMB-1",
		ProductType:           "HEART",
		StartedAt:             now.Add(-30 * time.Minute),
		OperationalDeadlineAt: now.Add(210 * time.Minute),
		EstimatedETAMinutes:   40,
	}

	// Compliant heart reading
	okPt := domain.TelemetryPoint{CaseID: "CASE-H1", ProductType: "HEART", TemperatureC: 4.5, ShockG: 0.5, SensorHealth: "OK"}
	a1, breach1, _ := eng.Evaluate(okPt, tc, now)
	if breach1 {
		t.Fatalf("expected compliant reading, got breach")
	}
	if a1.StorageComplianceStatus != "COMPLIANT" {
		t.Fatalf("expected COMPLIANT, got %s", a1.StorageComplianceStatus)
	}
	if a1.ModelValidationStatus != "UNVALIDATED_SYNTHETIC_DEMO" {
		t.Fatalf("must mark model unvalidated demo")
	}

	// Temperature breach on heart
	badPt := domain.TelemetryPoint{CaseID: "CASE-H1", ProductType: "HEART", TemperatureC: 12.0, ShockG: 5.2, SensorHealth: "DEGRADED"}
	tc.CumulativeExcursionSeconds = 120
	a2, breach2, reasons := eng.Evaluate(badPt, tc, now)
	if !breach2 || len(reasons) < 2 {
		t.Fatalf("expected temp + shock breach reasons, got breach=%v reasons=%v", breach2, reasons)
	}
	if a2.StorageComplianceStatus != "EXCURSION_ACTIVE" {
		t.Fatalf("expected EXCURSION_ACTIVE, got %s", a2.StorageComplianceStatus)
	}
	if a2.EstimatedRemainingWindowMinutes >= a2.OperationalDeadlineRemainingMinutes {
		t.Fatalf("expected excursion penalty to reduce demo remaining window")
	}

	// Platelets have a different envelope than refrigerated RBCs (20-24C is compliant!)
	platPt := domain.TelemetryPoint{CaseID: "CASE-P1", ProductType: "BLOOD_PLATELETS", TemperatureC: 22.0, ShockG: 0.5, SensorHealth: "OK"}
	_, platBreach, _ := eng.Evaluate(platPt, tc, now)
	if platBreach {
		t.Fatalf("expected platelets at 22C to be compliant under demo profile")
	}
}
