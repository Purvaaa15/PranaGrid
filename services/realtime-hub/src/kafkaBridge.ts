import { Kafka, Consumer } from "kafkajs";
import type { EventEnvelope } from "./types";

export const BROADCAST_TOPICS = [
  "telemetry.updated",
  "telemetry.breach",
  "viability.warning",
  "sensor.offline",
  "organ.allocated",
  "waitlist.updated",
  "allocation.approval_required",
  "reroute.proposed",
  "compliance.verified",
  "reroute.approved",
  "reroute.rejected",
  "emergency.workflow_completed",
];

export class KafkaBridge {
  private consumer: Consumer | null = null;

  constructor(
    private readonly brokers: string[],
    private readonly groupId: string,
    private readonly onEnvelope: (env: EventEnvelope) => Promise<void>
  ) {}

  async start(): Promise<void> {
    const kafka = new Kafka({ clientId: "pranagrid-realtime-hub", brokers: this.brokers });
    this.consumer = kafka.consumer({ groupId: this.groupId });
    await this.consumer.connect();
    for (const topic of BROADCAST_TOPICS) {
      await this.consumer.subscribe({ topic, fromBeginning: false });
    }
    await this.consumer.run({
      eachMessage: async ({ message }) => {
        if (!message.value) return;
        try {
          const parsed = JSON.parse(message.value.toString("utf-8")) as EventEnvelope;
          await this.onEnvelope(parsed);
        } catch (err) {
          console.error(JSON.stringify({ level: "warn", msg: "Failed parsing Kafka message", err: String(err) }));
        }
      },
    });
  }

  async stop(): Promise<void> {
    if (this.consumer) {
      await this.consumer.disconnect();
      this.consumer = null;
    }
  }
}
