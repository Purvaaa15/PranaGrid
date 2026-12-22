// Connects to realtime-hub over authenticated Socket.IO, joins room:case_<caseId>,
// records every live pranagrid.event with timestamps, and prints summary JSON on exit.
const path = require("path");
const { io } = require(path.join(__dirname, "../services/realtime-hub/node_modules/socket.io-client"));

const [url, token, caseId, timeoutMsStr] = process.argv.slice(2);
const timeoutMs = Number(timeoutMsStr || 25000);
const received = [];

const socket = io(url, {
  auth: { token },
  reconnection: true,
  timeout: 5000,
});

const done = () => {
  socket.close();
  console.log(JSON.stringify({ caseId, count: received.length, events: received }));
  process.exit(0);
};

const timer = setTimeout(done, timeoutMs);

socket.on("connect", () => {
  socket.emit("room:join", `room:case_${caseId}`, (ack) => {
    if (!ack?.ok) {
      console.error(JSON.stringify({ error: "room:join denied", ack }));
      clearTimeout(timer);
      process.exit(1);
    }
    console.error(`[ws] joined room:case_${caseId}`);
  });
});

socket.on("pranagrid.event", (env) => {
  received.push({
    event_type: env.event_type,
    event_id: env.event_id,
    correlation_id: env.correlation_id,
    producer: env.producer,
    received_at: new Date().toISOString(),
  });
  const types = new Set(received.map((e) => e.event_type));
  if (
    types.has("organ.allocated") &&
    types.has("telemetry.breach") &&
    types.has("reroute.proposed") &&
    types.has("emergency.workflow_completed")
  ) {
    clearTimeout(timer);
    setTimeout(done, 500);
  }
});

socket.on("connect_error", (err) => {
  console.error(`[ws] connect_error: ${err.message}`);
});
