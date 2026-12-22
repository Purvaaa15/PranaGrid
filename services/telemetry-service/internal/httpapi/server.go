package httpapi

import (
	"encoding/json"
	"fmt"
	"net/http"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/cache"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/processor"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/store"
)

func NewMux(proc *processor.Processor, s store.Store, c cache.LiveStateCache) http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ok", "service": "telemetry-service"})
	})

	mux.HandleFunc("GET /readyz", func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ready", "service": "telemetry-service"})
	})

	mux.HandleFunc("GET /metrics", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/plain; version=0.0.4")
		fmt.Fprintf(w, "# TYPE pranagrid_telemetry_ingested_total counter\npranagrid_telemetry_ingested_total %d\n", proc.Metrics.IngestedTotal.Load())
		fmt.Fprintf(w, "# TYPE pranagrid_telemetry_rejected_total counter\npranagrid_telemetry_rejected_total %d\n", proc.Metrics.RejectedTotal.Load())
		fmt.Fprintf(w, "# TYPE pranagrid_telemetry_duplicates_total counter\npranagrid_telemetry_duplicates_total %d\n", proc.Metrics.DuplicatesTotal.Load())
		fmt.Fprintf(w, "# TYPE pranagrid_telemetry_delayed_total counter\npranagrid_telemetry_delayed_total %d\n", proc.Metrics.DelayedTotal.Load())
		fmt.Fprintf(w, "# TYPE pranagrid_telemetry_breaches_total counter\npranagrid_telemetry_breaches_total %d\n", proc.Metrics.BreachesTotal.Load())
	})

	mux.HandleFunc("GET /api/v1/cases/{caseId}/status", func(w http.ResponseWriter, r *http.Request) {
		caseID := r.PathValue("caseId")
		st, err := c.GetTransportStatus(r.Context(), caseID)
		if err == nil && st != nil {
			writeJSON(w, http.StatusOK, st)
			return
		}
		tc, err := s.GetCase(r.Context(), caseID)
		if err != nil {
			writeJSON(w, http.StatusNotFound, map[string]string{"error": "case not found"})
			return
		}
		writeJSON(w, http.StatusOK, tc)
	})

	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Access-Control-Allow-Origin", "*")
		w.Header().Set("Access-Control-Allow-Methods", "GET, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Correlation-Id")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		mux.ServeHTTP(w, r)
	})
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(v)
}
