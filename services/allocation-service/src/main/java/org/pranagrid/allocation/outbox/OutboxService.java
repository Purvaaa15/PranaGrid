package org.pranagrid.allocation.outbox;

import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Writes domain events conforming to contracts/events/envelope.schema.json into the
 * transactional outbox table. Phase 5 attaches the Redpanda relay publisher.
 */
@Service
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;

    public OutboxService(OutboxEventRepository outboxEventRepository) {
        this.outboxEventRepository = outboxEventRepository;
    }

    @Transactional
    public OutboxEvent enqueue(String eventType, String partitionKey, String caseId, Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        String corrId = MDC.get("correlationId");
        if (corrId == null || corrId.isBlank()) {
            corrId = UUID.randomUUID().toString();
        }
        Instant now = Instant.now();

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", eventId.toString());
        envelope.put("event_type", eventType);
        envelope.put("event_version", 1);
        envelope.put("occurred_at", now.toString());
        envelope.put("producer", "allocation-service");
        envelope.put("correlation_id", corrId);
        envelope.put("case_id", caseId);
        envelope.put("payload", payload != null ? payload : Map.of());

        OutboxEvent event = new OutboxEvent(eventId, eventType, partitionKey, envelope, "PENDING", now);
        return outboxEventRepository.save(event);
    }
}
