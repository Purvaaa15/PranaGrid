package main

import (
	"context"
	"flag"
	"log/slog"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/broker"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/simulator"
)

func main() {
	brokersFlag := flag.String("brokers", "localhost:19092", "Comma-separated Redpanda/Kafka brokers")
	topicFlag := flag.String("topic", "telemetry.raw", "Target topic for raw telemetry")
	ticksFlag := flag.Int("ticks", 0, "Number of 1Hz ticks to emit (0 = run until Ctrl+C)")
	intervalFlag := flag.Duration("interval", 1*time.Second, "Emission interval per ambulance")
	flag.Parse()

	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	brokers := strings.Split(*brokersFlag, ",")
	pub := broker.NewKafkaPublisher(brokers)
	defer func() { _ = pub.Close() }()

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	scenarios := simulator.DefaultScenarios()
	logger.Info("starting PranaGrid multi-ambulance IoT simulator",
		"brokers", brokers, "topic", *topicFlag, "ambulances", len(scenarios), "ticks", *ticksFlag)

	ticker := time.NewTicker(*intervalFlag)
	defer ticker.Stop()

	tick := 0
	for {
		tick++
		now := time.Now().UTC()
		for _, sc := range scenarios {
			env, ok := simulator.BuildEnvelope(sc, tick, now)
			if !ok {
				logger.Info("simulating sensor dropout", "case_id", sc.CaseID, "ambulance_id", sc.AmbulanceID, "tick", tick)
				continue
			}
			if err := pub.Publish(ctx, *topicFlag, sc.CaseID, env); err != nil {
				logger.Error("publish failed", "case_id", sc.CaseID, "error", err.Error())
				continue
			}
			logger.Info("emitted telemetry",
				"case_id", sc.CaseID, "ambulance_id", sc.AmbulanceID, "tick", tick,
				"temp_c", env.Payload["temperature_c"], "shock_g", env.Payload["shock_g"])
		}

		if *ticksFlag > 0 && tick >= *ticksFlag {
			logger.Info("simulator completed configured ticks", "ticks", tick)
			return
		}

		select {
		case <-ctx.Done():
			logger.Info("simulator stopped")
			return
		case <-ticker.C:
		}
	}
}
