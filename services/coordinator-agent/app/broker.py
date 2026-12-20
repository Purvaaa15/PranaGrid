import json
import logging
import threading
import time
from typing import List

from agents.workflow import CoordinatorWorkflowService
from app.db import Database

logger = logging.getLogger("coordinator.broker")

SUBSCRIBED_TOPICS = ["telemetry.breach", "viability.warning", "hospital.icu_unavailable"]


class RedpandaWorker:
    """
    Optional background worker that consumes emergency events from Redpanda and
    flushes coordinator_events_outbox rows to Redpanda topics.
    Disabled by default during standalone tests (COORDINATOR_KAFKA_ENABLED=false).
    """

    def __init__(self, brokers: str, group_id: str, db: Database, workflow_service: CoordinatorWorkflowService):
        self.brokers: List[str] = [b.strip() for b in brokers.split(",") if b.strip()]
        self.group_id = group_id
        self.db = db
        self.workflow_service = workflow_service
        self._stop_event = threading.Event()
        self._threads: List[threading.Thread] = []

    def start(self) -> None:
        self._threads = [
            threading.Thread(target=self._consume_loop, daemon=True, name="coord-kafka-consumer"),
            threading.Thread(target=self._publish_outbox_loop, daemon=True, name="coord-outbox-relay"),
        ]
        for t in self._threads:
            t.start()
        logger.info("Started Redpanda worker for topics=%s", SUBSCRIBED_TOPICS)

    def stop(self) -> None:
        self._stop_event.set()
        for t in self._threads:
            t.join(timeout=3.0)

    def _consume_loop(self) -> None:
        from kafka import KafkaConsumer

        while not self._stop_event.is_set():
            consumer = None
            try:
                consumer = KafkaConsumer(
                    *SUBSCRIBED_TOPICS,
                    bootstrap_servers=self.brokers,
                    group_id=self.group_id,
                    enable_auto_commit=False,
                    auto_offset_reset="latest",
                    value_deserializer=lambda v: json.loads(v.decode("utf-8")),
                    consumer_timeout_ms=1000,
                )
                while not self._stop_event.is_set():
                    for msg in consumer:
                        if self._stop_event.is_set():
                            break
                        try:
                            env = msg.value
                            payload = env.get("payload") or {}
                            alert = payload.get("alert") or {}
                            event = {
                                "event_id": env["event_id"],
                                "case_id": env.get("case_id") or "UNKNOWN-CASE",
                                "incident_type": env.get("event_type", msg.topic),
                                "correlation_id": env.get("correlation_id"),
                                "current_hospital_id": payload.get("current_hospital_id"),
                                "product_type": payload.get("product_type", "HEART"),
                                "temperature_c": payload.get("temperature_c") or alert.get("temperature_c"),
                                "breach_details": alert.get("message") or str(payload.get("reasons", "")),
                            }
                            self.workflow_service.run_emergency_workflow(event)
                            consumer.commit()
                        except Exception as exc:
                            logger.warning("Failed processing Redpanda event on %s: %s", msg.topic, exc)
            except Exception as exc:
                logger.warning("Redpanda consumer error (retrying in 3s): %s", exc)
                time.sleep(3.0)
            finally:
                if consumer is not None:
                    try:
                        consumer.close()
                    except Exception:
                        pass

    def _publish_outbox_loop(self) -> None:
        from kafka import KafkaProducer

        producer = None
        while not self._stop_event.is_set():
            try:
                if producer is None:
                    producer = KafkaProducer(
                        bootstrap_servers=self.brokers,
                        value_serializer=lambda v: json.dumps(v).encode("utf-8"),
                        key_serializer=lambda k: k.encode("utf-8"),
                    )
                with self.db.connect() as conn:
                    rows = conn.execute(
                        "SELECT id, topic, partition_key, envelope_json FROM coordinator_events_outbox WHERE published = FALSE ORDER BY created_at ASC LIMIT 25"
                    ).fetchall()
                    for row in rows:
                        producer.send(row[1], key=row[2], value=row[3]).get(timeout=5)
                        conn.execute("UPDATE coordinator_events_outbox SET published = TRUE WHERE id = %s", (row[0],))
                    if rows:
                        conn.commit()
            except Exception as exc:
                logger.warning("Outbox relay warning: %s", exc)
                if producer is not None:
                    try:
                        producer.close()
                    except Exception:
                        pass
                    producer = None
            time.sleep(1.5)
        if producer is not None:
            try:
                producer.close()
            except Exception:
                pass
