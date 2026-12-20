export interface HubConfig {
  env: string;
  port: number;
  jwtSecret: string;
  jwtIssuer: string;
  mongoUri: string;
  mongoDbName: string;
  corsOrigins: string[];
  kafkaEnabled: boolean;
  kafkaBrokers: string[];
  kafkaGroupId: string;
  rateLimitMaxEvents: number;
  rateLimitWindowMs: number;
  dedupMaxSize: number;
  dedupTtlMs: number;
}

export function loadConfig(): HubConfig {
  const jwtSecret = process.env.JWT_SECRET ?? "";
  if (jwtSecret.length < 32) {
    throw new Error("JWT_SECRET must be set and at least 32 characters long");
  }
  const mongoUri = process.env.MONGODB_URI ?? "mongodb://127.0.0.1:27017/pranagrid_realtime";
  const dbFromUri = mongoUri.split("/").pop()?.split("?")[0] || "pranagrid_realtime";
  return {
    env: process.env.PRANAGRID_ENV ?? "development",
    port: Number(process.env.REALTIME_HUB_PORT ?? 8084),
    jwtSecret,
    jwtIssuer: process.env.JWT_ISSUER ?? "pranagrid-local",
    mongoUri,
    mongoDbName: process.env.MONGODB_DB_NAME ?? dbFromUri,
    corsOrigins: (process.env.CORS_ORIGINS ?? "http://localhost:5173,http://127.0.0.1:5173")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean),
    kafkaEnabled: (process.env.REALTIME_KAFKA_ENABLED ?? "false").toLowerCase() === "true",
    kafkaBrokers: (process.env.KAFKA_BROKERS ?? "127.0.0.1:19092")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean),
    kafkaGroupId: process.env.REALTIME_KAFKA_GROUP ?? "realtime-hub-v1",
    rateLimitMaxEvents: Number(process.env.SOCKET_RATE_LIMIT_MAX ?? 60),
    rateLimitWindowMs: Number(process.env.SOCKET_RATE_LIMIT_WINDOW_MS ?? 10_000),
    dedupMaxSize: 10_000,
    dedupTtlMs: 5 * 60_000,
  };
}
