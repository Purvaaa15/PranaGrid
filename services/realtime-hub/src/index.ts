import { loadConfig } from "./config";
import { KafkaBridge } from "./kafkaBridge";
import { createHub } from "./server";
import { MongoIncidentStore } from "./store";

async function main() {
  const cfg = loadConfig();
  const store = new MongoIncidentStore(cfg.mongoUri, cfg.mongoDbName);
  await store.connect();
  console.log(JSON.stringify({ level: "info", msg: "Connected to MongoDB", db: cfg.mongoDbName }));

  const hub = createHub(cfg, store);

  let bridge: KafkaBridge | null = null;
  if (cfg.kafkaEnabled) {
    bridge = new KafkaBridge(cfg.kafkaBrokers, cfg.kafkaGroupId, async (env) => {
      await hub.broadcastEnvelope(env);
    });
    await bridge.start();
    console.log(JSON.stringify({ level: "info", msg: "Started Redpanda consumer bridge", brokers: cfg.kafkaBrokers }));
  }

  hub.httpServer.listen(cfg.port, "127.0.0.1", () => {
    console.log(JSON.stringify({ level: "info", msg: "PranaGrid realtime-hub listening", port: cfg.port }));
  });

  const shutdown = async () => {
    console.log(JSON.stringify({ level: "info", msg: "Shutting down realtime-hub..." }));
    if (bridge) await bridge.stop();
    await hub.close();
    process.exit(0);
  };
  process.on("SIGINT", shutdown);
  process.on("SIGTERM", shutdown);
}

main().catch((err) => {
  console.error(JSON.stringify({ level: "error", msg: "Startup failed", err: String(err) }));
  process.exit(1);
});
