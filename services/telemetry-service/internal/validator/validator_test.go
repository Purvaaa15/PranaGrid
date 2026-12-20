package validator

import (
	"encoding/json"
	"testing"
	"time"

	"github.com/google/uuid"
)

func TestParseAndValidate_ValidAndDelayed(t *testing.T) {
	now := time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)
	recorded := now.Add(-20 * time.Second).Format(time.RFC3339Nano)
	raw, _ := json.Marshal(map[string]any{
		"event_id":       uuid.NewString(),
		"event_type":     "telemetry.raw",
		"event_version":  1,
		"occurred_at":    recorded,
		"producer":       "iot-simulator",
		"correlation_id": uuid.NewString(),
		"case_id":        "CASE-1",
		"payload": map[string]any{
			"ambulance_id":  "AMB-1",
			"product_type":  "KIDNEY",
			"latitude":      28.61,
			"longitude":     77.20,
			"speed_kmph":    60.0,
			"temperature_c": 4.2,
			"shock_g":       0.4,
			"humidity_pct":  65.0,
			"sensor_health": "OK",
			"recorded_at":   recorded,
		},
	})

	_, pt, _, err := ParseAndValidate(raw, now, 10*time.Second)
	if err != nil {
		t.Fatalf("expected valid message, got error: %v", err)
	}
	if !pt.Delayed {
		t.Fatalf("expected delayed=true for 20s-old message with 10s threshold")
	}
	if pt.ProductType != "KIDNEY" {
		t.Fatalf("expected KIDNEY, got %s", pt.ProductType)
	}
}

func TestParseAndValidate_RejectsMalformed(t *testing.T) {
	now := time.Now().UTC()
	cases := []struct {
		name string
		raw  string
	}{
		{"bad json", `{not-json`},
		{"bad uuid", `{"event_id":"abc","event_version":1,"case_id":"C1","payload":{}}`},
		{"out of range lat", `{"event_id":"` + uuid.NewString() + `","event_version":1,"case_id":"C1","occurred_at":"` + now.Format(time.RFC3339) + `","payload":{"ambulance_id":"A1","product_type":"KIDNEY","latitude":120,"longitude":77,"speed_kmph":40,"temperature_c":4,"shock_g":0.5,"humidity_pct":60}}`},
		{"unsupported product", `{"event_id":"` + uuid.NewString() + `","event_version":1,"case_id":"C1","occurred_at":"` + now.Format(time.RFC3339) + `","payload":{"ambulance_id":"A1","product_type":"UNKNOWN","latitude":28,"longitude":77,"speed_kmph":40,"temperature_c":4,"shock_g":0.5,"humidity_pct":60}}`},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if _, _, _, err := ParseAndValidate([]byte(tc.raw), now, 10*time.Second); err == nil {
				t.Fatalf("expected error for %s, got nil", tc.name)
			}
		})
	}
}
