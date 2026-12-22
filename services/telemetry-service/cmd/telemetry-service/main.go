package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/broker"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/cache"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/config"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/grpcapi"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/httpapi"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/monitor"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/processor"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/store"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/viability"
	"google.golang.org/grpc"
)

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	cfg, err := config.Load()
	if err != nil {
		logger.Error("config load failed", "error", err.Error())
		os.Exit(1)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	pgStore, err := store.NewPostgresStore(ctx, cfg.PostgresDSN(), cfg.MigrationsPath)
	if err != nil {
		logger.Error("timescaledb init failed", "error", err.Error())
		os.Exit(1)
	}
	defer pgStore.Close()
	logger.Info("connected to TimescaleDB and applied schema", "host", cfg.PostgresHost, "port", cfg.PostgresPort, "db", cfg.TelemetryDBName)

	redisCache, err := cache.NewRedisCache(ctx, cfg.RedisAddr(), cfg.RedisPassword, cfg.RedisTTL)
	if err != nil {
		logger.Error("redis init failed", "error", err.Error())
		os.Exit(1)
	}
	defer func() { _ = redisCache.Close() }()
	logger.Info("connected to Redis", "addr", cfg.RedisAddr())

	publisher := broker.NewKafkaPublisher(cfg.KafkaBrokers)
	defer func() { _ = publisher.Close() }()

	grpcImpl := grpcapi.NewServer(pgStore, redisCache)
	engine := viability.NewEngine()
	proc := processor.NewProcessor(
		pgStore, redisCache, publisher, engine,
		processor.Topics{
			RawDLQ:    cfg.TopicRawDLQ,
			Updated:   cfg.TopicUpdated,
			Breach:    cfg.TopicBreach,
			Viability: cfg.TopicViability,
		},
		cfg.DelayedThreshold,
		grpcImpl.Broadcast,
		logger,
	)

	// Start offline sensor monitor
	offlineMon := monitor.NewOfflineMonitor(
		pgStore, redisCache, publisher, cfg.TopicSensorOff,
		cfg.SensorOfflineTimeout, cfg.OfflineCheckInterval, logger,
	)
	go offlineMon.Run(ctx)

	// Start gRPC server
	grpcLis, err := net.Listen("tcp", fmt.Sprintf(":%d", cfg.GRPCPort))
	if err != nil {
		logger.Error("grpc listen failed", "error", err.Error())
		os.Exit(1)
	}
	grpcServer := grpc.NewServer()
	grpcapi.RegisterTelemetryService(grpcServer, grpcImpl)
	go func() {
		logger.Info("gRPC server listening", "port", cfg.GRPCPort, "codec", grpcapi.JSONCodecName)
		if err := grpcServer.Serve(grpcLis); err != nil {
			logger.Error("grpc serve failed", "error", err.Error())
		}
	}()

	// Start HTTP health/metrics server
	httpServer := &http.Server{
		Addr:              fmt.Sprintf(":%d", cfg.HTTPPort),
		Handler:           httpapi.NewMux(proc, pgStore, redisCache),
		ReadHeaderTimeout: 5 * time.Second,
	}
	go func() {
		logger.Info("HTTP health/metrics server listening", "port", cfg.HTTPPort)
		if err := httpServer.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			logger.Error("http serve failed", "error", err.Error())
		}
	}()

	// Start Redpanda consumer for organ.allocated (auto-initializes transport cases from allocation-service)
	go func() {
		allocReader := broker.NewKafkaReader(cfg.KafkaBrokers, cfg.KafkaGroupID+"-alloc", "organ.allocated")
		defer func() { _ = allocReader.Close() }()
		logger.Info("consuming Redpanda topic", "topic", "organ.allocated")
		for {
			msg, err := allocReader.FetchMessage(ctx)
			if err != nil {
				if ctx.Err() != nil {
					return
				}
				time.Sleep(500 * time.Millisecond)
				continue
			}
			var env domain.EventEnvelope
			if err := json.Unmarshal(msg.Value, &env); err == nil && env.CaseID != "" {
				dup, _ := pgStore.IsDuplicate(ctx, env.EventID)
				if !dup {
					organType, _ := env.Payload["organType"].(string)
					if organType == "" {
						organType = "HEART"
					}
					ambID := "AMB-UNASSIGNED"
					if v, ok := env.Payload["ambulance_id"].(string); ok && v != "" {
						ambID = v
					}
					_, _ = pgStore.GetOrInitCase(ctx, env.CaseID, ambID, organType, env.OccurredAt, 0, 240)
					_ = pgStore.MarkProcessed(ctx, env.EventID, time.Now().UTC())
					logger.Info("initialized transport case from organ.allocated", "case_id", env.CaseID, "organ_type", organType, "correlation_id", env.CorrelationID)
				}
			}
			_ = allocReader.CommitMessages(ctx, msg)
		}
	}()

	// Start Redpanda consumer loop for telemetry.raw
	reader := broker.NewKafkaReader(cfg.KafkaBrokers, cfg.KafkaGroupID, cfg.TopicRaw)
	defer func() { _ = reader.Close() }()
	logger.Info("consuming Redpanda topic", "topic", cfg.TopicRaw, "brokers", cfg.KafkaBrokers, "group", cfg.KafkaGroupID)

	for {
		msg, err := reader.FetchMessage(ctx)
		if err != nil {
			if ctx.Err() != nil {
				break
			}
			logger.Warn("kafka fetch error", "error", err.Error())
			time.Sleep(500 * time.Millisecond)
			continue
		}
		if err := proc.ProcessMessage(ctx, msg.Value); err != nil {
			logger.Error("failed processing telemetry message; will retry", "error", err.Error(), "offset", msg.Offset)
			time.Sleep(500 * time.Millisecond)
			continue
		}
		if err := reader.CommitMessages(ctx, msg); err != nil && ctx.Err() == nil {
			logger.Warn("failed committing kafka offset", "error", err.Error(), "offset", msg.Offset)
		}
	}

	logger.Info("shutting down telemetry-service...")
	grpcServer.GracefulStop()
	shutCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_ = httpServer.Shutdown(shutCtx)
}
