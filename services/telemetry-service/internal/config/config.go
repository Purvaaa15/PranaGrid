package config

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"
)

type Config struct {
	Env string

	// Database (TimescaleDB)
	PostgresHost     string
	PostgresPort     int
	TelemetryDBName  string
	TelemetryDBUser  string
	TelemetryDBPass  string
	MigrationsPath   string

	// Redis
	RedisHost     string
	RedisPort     int
	RedisPassword string
	RedisTTL      time.Duration

	// Redpanda / Kafka
	KafkaBrokers      []string
	KafkaGroupID      string
	TopicRaw          string
	TopicRawDLQ       string
	TopicUpdated      string
	TopicBreach       string
	TopicViability    string
	TopicSensorOff    string

	// Servers
	GRPCPort int
	HTTPPort int

	// Operational thresholds
	DelayedThreshold      time.Duration
	SensorOfflineTimeout  time.Duration
	OfflineCheckInterval  time.Duration
}

func Load() (Config, error) {
	cfg := Config{
		Env:                  envStr("PRANAGRID_ENV", "development"),
		PostgresHost:         envStr("POSTGRES_HOST", "localhost"),
		PostgresPort:         envInt("POSTGRES_PORT", 5433),
		TelemetryDBName:      envStr("TELEMETRY_DB_NAME", "pranagrid_telemetry"),
		TelemetryDBUser:      envStr("TELEMETRY_DB_USER", "telemetry_user"),
		TelemetryDBPass:      os.Getenv("TELEMETRY_DB_PASSWORD"),
		MigrationsPath:       envStr("TELEMETRY_MIGRATIONS_PATH", "migrations/001_init_timescaledb.sql"),
		RedisHost:            envStr("REDIS_HOST", "localhost"),
		RedisPort:            envInt("REDIS_PORT", 6380),
		RedisPassword:        os.Getenv("REDIS_PASSWORD"),
		RedisTTL:             time.Duration(envInt("REDIS_STATE_TTL_SEC", 3600)) * time.Second,
		KafkaBrokers:         splitCSV(envStr("KAFKA_BROKERS", "localhost:19092")),
		KafkaGroupID:         envStr("KAFKA_GROUP_ID", "telemetry-service-v1"),
		TopicRaw:             envStr("TOPIC_TELEMETRY_RAW", "telemetry.raw"),
		TopicRawDLQ:          envStr("TOPIC_TELEMETRY_RAW_DLQ", "telemetry.raw.dlq"),
		TopicUpdated:         envStr("TOPIC_TELEMETRY_UPDATED", "telemetry.updated"),
		TopicBreach:          envStr("TOPIC_TELEMETRY_BREACH", "telemetry.breach"),
		TopicViability:       envStr("TOPIC_VIABILITY_WARNING", "viability.warning"),
		TopicSensorOff:       envStr("TOPIC_SENSOR_OFFLINE", "sensor.offline"),
		GRPCPort:             envInt("TELEMETRY_GRPC_PORT", 50051),
		HTTPPort:             envInt("TELEMETRY_HTTP_PORT", 8082),
		DelayedThreshold:     time.Duration(envInt("TELEMETRY_DELAYED_THRESHOLD_SEC", 10)) * time.Second,
		SensorOfflineTimeout: time.Duration(envInt("SENSOR_OFFLINE_THRESHOLD_SEC", 15)) * time.Second,
		OfflineCheckInterval: time.Duration(envInt("SENSOR_OFFLINE_CHECK_INTERVAL_SEC", 5)) * time.Second,
	}
	if cfg.TelemetryDBPass == "" {
		return cfg, fmt.Errorf("TELEMETRY_DB_PASSWORD must be set")
	}
	return cfg, nil
}

func (c Config) PostgresDSN() string {
	return fmt.Sprintf("postgres://%s:%s@%s:%d/%s?sslmode=disable",
		c.TelemetryDBUser, c.TelemetryDBPass, c.PostgresHost, c.PostgresPort, c.TelemetryDBName)
}

func (c Config) RedisAddr() string {
	return fmt.Sprintf("%s:%d", c.RedisHost, c.RedisPort)
}

func envStr(key, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(key)); v != "" {
		return v
	}
	return fallback
}

func envInt(key string, fallback int) int {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	n, err := strconv.Atoi(v)
	if err != nil {
		return fallback
	}
	return n
}

func splitCSV(raw string) []string {
	parts := strings.Split(raw, ",")
	out := make([]string, 0, len(parts))
	for _, p := range parts {
		if s := strings.TrimSpace(p); s != "" {
			out = append(out, s)
		}
	}
	return out
}
