import cors from "cors";
import crypto from "crypto";
import express, { Request, Response } from "express";
import http from "http";
import { Server as SocketIOServer, Socket } from "socket.io";
import { verifyToken } from "./auth";
import { canJoinRoom } from "./authorization";
import type { HubConfig } from "./config";
import { EventDeduplicator } from "./dedup";
import { SocketRateLimiter } from "./rateLimiter";
import type { IncidentStore } from "./store";
import type { AckResponse, AuthUser, EventEnvelope, IncidentEntryType, IncidentLogEntry } from "./types";

const ALLOWED_ENTRY_TYPES = new Set<IncidentEntryType>([
  "CONTROL_ROOM_CHAT",
  "PARAMEDIC_NOTE",
  "VOICE_TRANSCRIPT",
  "SHIFT_HANDOVER",
  "EMERGENCY_ACK",
]);

export interface HubInstance {
  app: express.Express;
  httpServer: http.Server;
  io: SocketIOServer;
  broadcastEnvelope: (env: EventEnvelope) => Promise<boolean>;
  close: () => Promise<void>;
}

export function createHub(cfg: HubConfig, store: IncidentStore): HubInstance {
  const app = express();
  app.use(cors({ origin: cfg.corsOrigins, credentials: true }));
  app.use(express.json({ limit: "1mb" }));

  const httpServer = http.createServer(app);
  const io = new SocketIOServer(httpServer, {
    cors: { origin: cfg.corsOrigins, methods: ["GET", "POST"], credentials: true },
    pingInterval: 15_000,
    pingTimeout: 10_000,
  });

  const dedup = new EventDeduplicator(cfg.dedupMaxSize, cfg.dedupTtlMs);
  const rateLimiter = new SocketRateLimiter(cfg.rateLimitMaxEvents, cfg.rateLimitWindowMs);

  let connectedClients = 0;
  let eventsBroadcastTotal = 0;
  let duplicatesDroppedTotal = 0;

  // Broadcast a standard PranaGrid Event Envelope into authorized rooms
  const broadcastEnvelope = async (env: EventEnvelope): Promise<boolean> => {
    if (!env.event_id || dedup.isDuplicate(env.event_id)) {
      duplicatesDroppedTotal++;
      return false;
    }
    const targetRooms: string[] = [];
    if (env.case_id) {
      targetRooms.push(`room:case_${env.case_id}`);
      await store.append({
        id: crypto.randomUUID(),
        eventId: env.event_id,
        caseId: env.case_id,
        entryType: "SYSTEM_EVENT",
        actorId: env.producer || "system",
        actorEmail: `${env.producer || "system"}@pranagrid.local`,
        actorRole: "SYSTEM",
        message: env.event_type,
        metadata: { payload: env.payload, correlation_id: env.correlation_id },
        createdAt: env.occurred_at || new Date().toISOString(),
      });
    }
    const payload = env.payload ?? {};
    if (typeof payload.receivingHospitalId === "string") {
      targetRooms.push(`room:hospital_${payload.receivingHospitalId}`);
    }
    if (typeof payload.ambulance_id === "string") {
      targetRooms.push(`room:ambulance_${payload.ambulance_id}`);
    }
    if (typeof payload.region_id === "string") {
      targetRooms.push(`room:traffic_${payload.region_id}`);
    }

    for (const room of new Set(targetRooms)) {
      io.to(room).emit("pranagrid.event", env);
    }
    eventsBroadcastTotal++;
    return true;
  };

  // --- REST APIs ---
  app.get("/healthz", (_req: Request, res: Response) => {
    res.json({ status: "ok", service: "realtime-hub", connectedClients });
  });

  app.get("/readyz", (_req: Request, res: Response) => {
    res.json({ status: "ready", service: "realtime-hub" });
  });

  app.get("/metrics", (_req: Request, res: Response) => {
    res.type("text/plain; version=0.0.4").send(
      [
        "# TYPE pranagrid_realtime_connected_clients gauge",
        `pranagrid_realtime_connected_clients ${connectedClients}`,
        "# TYPE pranagrid_realtime_events_broadcast_total counter",
        `pranagrid_realtime_events_broadcast_total ${eventsBroadcastTotal}`,
        "# TYPE pranagrid_realtime_duplicates_dropped_total counter",
        `pranagrid_realtime_duplicates_dropped_total ${duplicatesDroppedTotal}`,
      ].join("\n") + "\n"
    );
  });

  // Simple REST middleware validating Bearer JWT
  const requireAuth = (req: Request, res: Response, next: express.NextFunction) => {
    const header = req.headers.authorization;
    if (!header || !header.startsWith("Bearer ")) {
      res.status(401).json({ error: "Missing Bearer token" });
      return;
    }
    try {
      (req as Request & { user?: AuthUser }).user = verifyToken(header.slice(7).trim(), cfg.jwtSecret, cfg.jwtIssuer);
      next();
    } catch {
      res.status(401).json({ error: "Invalid or expired JWT" });
    }
  };

  app.get("/api/v1/cases/:caseId/incidents", requireAuth, async (req: Request, res: Response) => {
    const user = (req as Request & { user: AuthUser }).user;
    const caseId = String(req.params.caseId);
    const check = canJoinRoom(user, `room:case_${caseId}`);
    if (!check.allowed) {
      res.status(403).json({ error: check.reason });
      return;
    }
    const items = await store.listByCase(caseId, Number(req.query.limit ?? 100));
    res.json({ caseId, items });
  });

  app.post("/api/v1/events/publish", requireAuth, async (req: Request, res: Response) => {
    const env = req.body as EventEnvelope;
    if (!env?.event_id || !env?.event_type) {
      res.status(400).json({ error: "event_id and event_type are required" });
      return;
    }
    const delivered = await broadcastEnvelope(env);
    res.status(delivered ? 202 : 200).json({ ok: true, duplicate: !delivered });
  });

  // --- Socket.IO Authentication Middleware ---
  io.use((socket: Socket, next) => {
    const authToken =
      (typeof socket.handshake.auth?.token === "string" && socket.handshake.auth.token) ||
      (typeof socket.handshake.headers.authorization === "string" &&
      socket.handshake.headers.authorization.startsWith("Bearer ")
        ? socket.handshake.headers.authorization.slice(7).trim()
        : "");
    if (!authToken) {
      next(new Error("UNAUTHORIZED: Bearer JWT required"));
      return;
    }
    try {
      socket.data.user = verifyToken(authToken, cfg.jwtSecret, cfg.jwtIssuer);
      next();
    } catch {
      next(new Error("UNAUTHORIZED: Invalid or expired JWT"));
    }
  });

  // --- Socket.IO Connection Lifecycle ---
  io.on("connection", (socket: Socket) => {
    const user = socket.data.user as AuthUser;
    connectedClients++;

    socket.on("room:join", (room: string, ack?: (r: AckResponse) => void) => {
      if (!rateLimiter.allow(socket.id)) {
        ack?.({ ok: false, error: "RATE_LIMITED", timestamp: new Date().toISOString() });
        return;
      }
      const decision = canJoinRoom(user, String(room ?? ""));
      if (!decision.allowed) {
        ack?.({ ok: false, error: decision.reason ?? "FORBIDDEN", room, timestamp: new Date().toISOString() });
        return;
      }
      void socket.join(room);
      ack?.({ ok: true, room, timestamp: new Date().toISOString() });
    });

    socket.on("room:leave", (room: string, ack?: (r: AckResponse) => void) => {
      void socket.leave(room);
      ack?.({ ok: true, room, timestamp: new Date().toISOString() });
    });

    socket.on(
      "incident:message",
      async (
        payload: {
          eventId?: string;
          caseId?: string;
          entryType?: IncidentEntryType;
          message?: string;
          metadata?: Record<string, unknown>;
        },
        ack?: (r: AckResponse) => void
      ) => {
        if (!rateLimiter.allow(socket.id)) {
          ack?.({ ok: false, error: "RATE_LIMITED", timestamp: new Date().toISOString() });
          return;
        }
        const caseId = String(payload?.caseId ?? "").trim();
        const message = String(payload?.message ?? "").trim();
        const entryType = (payload?.entryType ?? "CONTROL_ROOM_CHAT") as IncidentEntryType;
        if (!caseId || !message || !ALLOWED_ENTRY_TYPES.has(entryType)) {
          ack?.({ ok: false, error: "INVALID_INCIDENT_PAYLOAD", timestamp: new Date().toISOString() });
          return;
        }
        const room = `room:case_${caseId}`;
        if (!canJoinRoom(user, room).allowed) {
          ack?.({ ok: false, error: "FORBIDDEN", room, timestamp: new Date().toISOString() });
          return;
        }
        const eventId = payload?.eventId || crypto.randomUUID();
        if (dedup.isDuplicate(eventId)) {
          duplicatesDroppedTotal++;
          ack?.({ ok: true, duplicate: true, room, timestamp: new Date().toISOString() });
          return;
        }
        const entry: IncidentLogEntry = {
          id: crypto.randomUUID(),
          eventId,
          caseId,
          entryType,
          actorId: user.userId,
          actorEmail: user.email,
          actorRole: user.role,
          message: message.slice(0, 2000),
          metadata: payload?.metadata,
          createdAt: new Date().toISOString(),
        };
        const inserted = await store.append(entry);
        if (inserted) {
          io.to(room).emit("incident:message", entry);
        }
        ack?.({ ok: true, id: entry.id, room, duplicate: !inserted, timestamp: entry.createdAt });
      }
    );

    socket.on("disconnect", () => {
      connectedClients = Math.max(0, connectedClients - 1);
      rateLimiter.remove(socket.id);
    });
  });

  const close = async () => {
    await new Promise<void>((resolve) => io.close(() => resolve()));
    await new Promise<void>((resolve) => httpServer.close(() => resolve()));
    await store.close();
  };

  return { app, httpServer, io, broadcastEnvelope, close };
}
