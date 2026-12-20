package viability

import (
	"fmt"
	"math"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
)

// StorageProfile defines configurable, NON-CLINICAL DEMO envelopes for software testing.
// Real deployments MUST replace these with validated, protocol-authorized clinical models.
type StorageProfile struct {
	ProductType              string
	MinTempC                 float64
	MaxTempC                 float64
	MaxShockG                float64
	DemoOperationalWindowMin float64
	BaseUncertaintyMin       float64
	ValidationStatus         string
	Limitations              string
}

var demoProfiles = map[string]StorageProfile{
	"KIDNEY": {
		ProductType: "KIDNEY", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 4.0,
		DemoOperationalWindowMin: 720, BaseUncertaintyMin: 45,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; not a validated clinical viability prediction. Requires surgeon review and official organ-preservation protocol.",
	},
	"LIVER": {
		ProductType: "LIVER", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 3.5,
		DemoOperationalWindowMin: 480, BaseUncertaintyMin: 35,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; not a validated clinical viability prediction. Requires surgeon review.",
	},
	"HEART": {
		ProductType: "HEART", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 3.0,
		DemoOperationalWindowMin: 240, BaseUncertaintyMin: 25,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; not a validated clinical viability prediction. Actual preservation window depends on modality (cold storage vs perfusion).",
	},
	"LUNG": {
		ProductType: "LUNG", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 3.0,
		DemoOperationalWindowMin: 300, BaseUncertaintyMin: 30,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; not a validated clinical viability prediction.",
	},
	"CORNEA": {
		ProductType: "CORNEA", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 4.0,
		DemoOperationalWindowMin: 1440, BaseUncertaintyMin: 60,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; actual window depends on preservation medium.",
	},
	"PANCREAS": {
		ProductType: "PANCREAS", MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 3.5,
		DemoOperationalWindowMin: 480, BaseUncertaintyMin: 35,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative software-testing envelope only; not a validated clinical viability prediction.",
	},
	"BLOOD_PACKED_RBC": {
		ProductType: "BLOOD_PACKED_RBC", MinTempC: 1.0, MaxTempC: 6.0, MaxShockG: 5.0,
		DemoOperationalWindowMin: 360, BaseUncertaintyMin: 20,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative transport storage-compliance envelope; validate against local blood-bank SOPs and product-specific rules.",
	},
	"BLOOD_PLATELETS": {
		ProductType: "BLOOD_PLATELETS", MinTempC: 20.0, MaxTempC: 24.0, MaxShockG: 4.0,
		DemoOperationalWindowMin: 240, BaseUncertaintyMin: 20,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "Illustrative transport storage-compliance envelope (platelets differ from refrigerated RBCs); validate against blood-bank SOPs.",
	},
}

// ProfileFor returns the configured demo profile for a product type.
func ProfileFor(productType string) StorageProfile {
	if p, ok := demoProfiles[productType]; ok {
		return p
	}
	return StorageProfile{
		ProductType: productType, MinTempC: 2.0, MaxTempC: 8.0, MaxShockG: 4.0,
		DemoOperationalWindowMin: 240, BaseUncertaintyMin: 45,
		ValidationStatus: "UNVALIDATED_SYNTHETIC_DEMO",
		Limitations:      "No product-specific model configured; using fallback demo envelope.",
	}
}

// Engine evaluates storage-condition compliance separately from clinical viability.
type Engine struct{}

func NewEngine() *Engine { return &Engine{} }

// Evaluate returns a ViabilityAssessment with all 4 distinct operational metrics.
func (e *Engine) Evaluate(pt domain.TelemetryPoint, tc domain.TransportCase, now time.Time) (domain.ViabilityAssessment, bool, []string) {
	profile := ProfileFor(pt.ProductType)
	var reasons []string
	breach := false

	if pt.TemperatureC < profile.MinTempC || pt.TemperatureC > profile.MaxTempC {
		breach = true
		reasons = append(reasons, fmt.Sprintf("temperature %.2fC outside demo storage range [%.1fC, %.1fC]",
			pt.TemperatureC, profile.MinTempC, profile.MaxTempC))
	}
	if pt.ShockG > profile.MaxShockG {
		breach = true
		reasons = append(reasons, fmt.Sprintf("shock %.2fg exceeds demo threshold %.1fg", pt.ShockG, profile.MaxShockG))
	}
	if pt.SensorHealth == "FAULT" {
		breach = true
		reasons = append(reasons, "sensor reported FAULT state")
	}

	storageStatus := "COMPLIANT"
	if breach {
		storageStatus = "EXCURSION_ACTIVE"
	} else if tc.CumulativeExcursionSeconds > 0 {
		storageStatus = "PRIOR_EXCURSION_RECORDED"
	}

	deadlineRemainingMin := 0.0
	if !tc.OperationalDeadlineAt.IsZero() {
		deadlineRemainingMin = round1(tc.OperationalDeadlineAt.Sub(now).Minutes())
	} else {
		elapsedMin := now.Sub(tc.StartedAt).Minutes()
		if elapsedMin < 0 {
			elapsedMin = 0
		}
		deadlineRemainingMin = round1(profile.DemoOperationalWindowMin - elapsedMin)
	}

	// Demo operational window adjustment (NOT a validated clinical survival equation).
	excursionPenaltyMin := (tc.CumulativeExcursionSeconds / 60.0) * 2.0
	remainingWindow := round1(deadlineRemainingMin - excursionPenaltyMin)
	uncertainty := round1(profile.BaseUncertaintyMin + (tc.CumulativeExcursionSeconds/60.0)*1.5)

	clinicalStatus := "REQUIRES_CLINICAL_MODEL_VALIDATION"
	if breach || remainingWindow < tc.EstimatedETAMinutes {
		clinicalStatus = "REVIEW_URGENT_UNVALIDATED_DEMO_ESTIMATE"
	}

	assessment := domain.ViabilityAssessment{
		CaseID:                              pt.CaseID,
		ProductType:                         pt.ProductType,
		ModelValidationStatus:               profile.ValidationStatus,
		ClinicalViabilityStatus:             clinicalStatus,
		StorageComplianceStatus:             storageStatus,
		BreachActive:                        breach,
		BreachReasons:                       reasons,
		CumulativeExcursionSeconds:          round1(tc.CumulativeExcursionSeconds),
		TransportETAMinutes:                 round1(tc.EstimatedETAMinutes),
		OperationalDeadlineRemainingMinutes: deadlineRemainingMin,
		EstimatedRemainingWindowMinutes:     remainingWindow,
		UncertaintyMinutes:                  uncertainty,
		ModelLimitations:                    profile.Limitations,
		EvaluatedAt:                         now.UTC(),
	}
	return assessment, breach, reasons
}

func round1(v float64) float64 {
	return math.Round(v*10) / 10
}
