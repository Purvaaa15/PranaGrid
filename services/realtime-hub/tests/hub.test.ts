import assert from "node:assert/strict";
import test from "node:test";
import jwt from "jsonwebtoken";
import { io as clientIo } from "socket.io-client";
import { canJoinRoom } from "../src/authorization";
import { EventDeduplicator } from "../src/dedup";
import { createHub } from "../src/server";
import { MemoryIncidentStore } from "../src/store";
import type { HubConfig } from "../src/config";

const SECRET = "pranagrid-realtime-hub-test-secret-key-32bytes!";
const ISSUER = "pranagrid-test";

function sign(claims: Record<string, unknown>) {
  return jwt.sign({ ...claims }, SECRET, { issuer: ISSUER, expiresIn: "15m" });
}

test("role-based room authorization blocks cross-hospital and unauthorized rooms", () => {
  const coord = { userId: "u1", email: "c@h1.org", role: "HOSPITAL_COORDINATOR" as const, hospitalId: "H1" };
  assert.equal(canJoinRoom(coord, "room:hospital_H1").allowed, true);
  assert.equal(canJoinRoom(coord, "room:hospital_H2").allowed, false);
  assert.equal(canJoinRoom(coord, "room:traffic_NORTH").allowed, false);

  const paramedic = { userId: "u2", email: "p@amb.org", role: "AMBULANCE_PARAMEDIC" as const, ambulanceId: "AMB-1" };
  assert.equal(canJoinRoom(paramedic, "room:ambulance_AMB-1").allowed, true);
  assert.equal(canJoinRoom(paramedic, "room:ambulance_AMB-2").allowed, false);
});

test("deduplicator drops repeated event IDs within TTL", () => {
  const dedup = new EventDeduplicator(100, 1000);
  assert.equal(dedup.isDuplicate("e1", 100), false);
  assert.equal(dedup.isDuplicate("e1", 200), true);
  assert.equal(dedup.isDuplicate("e1", 1500), false);
});

test("Socket.IO hub enforces JWT auth, room auth, acks, dedup, and broadcasts", async () => {
  const cfg: HubConfig = {
    env: "test", port: 0, jwtSecret: SECRET, jwtIssuer: ISSUER,
    mongoUri: "", mongoDbName: "test", corsOrigins: ["*"],
    kafkaEnabled: false, kafkaBrokers: [], kafkaGroupId: "test",
    rateLimitMaxEvents: 50, rateLimitWindowMs: 10_000, dedupMaxSize: 500, dedupTtlMs: 60_000,
  };
  const store = new MemoryIncidentStore();
  const hub = createHub(cfg, store);
  await new Promise<void>((resolve) => hub.httpServer.listen(0, "127.0.0.1", resolve));
  const addr = hub.httpServer.address();
  assert.ok(addr && typeof addr === "object");
  const url = `http://127.0.0.1:${addr.port}`;

  // 1. Unauthenticated connection rejected
  const badSock = clientIo(url, { reconnection: false, timeout: 2000 });
  const badErr = await new Promise<Error>((resolve) => badSock.once("connect_error", resolve));
  assert.match(badErr.message, /UNAUTHORIZED/);
  badSock.close();

  // 2. Authenticated surgeon joins room:case_CASE-1, blocked from room:hospital_H2
  const token = sign({ sub: "surg-1", email: "surg@h1.org", role: "TRANSPLANT_SURGEON", hospitalId: "H1" });
  const sock = clientIo(url, { auth: { token }, reconnection: false });
  await new Promise<void>((resolve, reject) => { sock.once("connect", resolve); sock.once("connect_error", reject); });

  const denied = await new Promise<{ ok: boolean }>((resolve) => sock.emit("room:join", "room:hospital_H2", resolve));
  assert.equal(denied.ok, false);

  const joined = await new Promise<{ ok: boolean }>((resolve) => sock.emit("room:join", "room:case_CASE-1", resolve));
  assert.equal(joined.ok, true);

  // 3. Incident message persisted, acked, and duplicate dropped
  const received = new Promise<{ message: string }>((resolve) => sock.once("incident:message", resolve));
  const ack1 = await new Promise<{ ok: boolean; duplicate?: boolean }>((resolve) =>
    sock.emit("incident:message", { eventId: "msg-1", caseId: "CASE-1", entryType: "PARAMEDIC_NOTE", message: "Cooler temp rising" }, resolve)
  );
  assert.equal(ack1.ok, true);
  assert.equal((await received).message, "Cooler temp rising");

  const ack2 = await new Promise<{ ok: boolean; duplicate?: boolean }>((resolve) =>
    sock.emit("incident:message", { eventId: "msg-1", caseId: "CASE-1", entryType: "PARAMEDIC_NOTE", message: "Cooler temp rising" }, resolve)
  );
  assert.equal(ack2.duplicate, true);

  // 4. Broadcast envelope reaches subscribed room
  const evtP = new Promise<{ event_type: string }>((resolve) => sock.once("pranagrid.event", resolve));
  await hub.broadcastEnvelope({
    event_id: "evt-b1", event_type: "telemetry.breach", event_version: 1,
    occurred_at: new Date().toISOString(), producer: "telemetry-service",
    correlation_id: "corr-1", case_id: "CASE-1", payload: { temperature_c: 11.6 },
  });
  assert.equal((await evtP).event_type, "telemetry.breach");

  const logs = await store.listByCase("CASE-1");
  assert.equal(logs.length, 2); // 1 paramedic note + 1 system event

  sock.close();
  await hub.close();
});
