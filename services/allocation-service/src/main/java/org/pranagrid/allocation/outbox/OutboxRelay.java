package org.pranagrid.allocation.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Transactional Outbox relay publishing PENDING events from PostgreSQL to Redpanda.
 * Disabled in standalone mode; enable with ALLOCATION_KAFKA_ENABLED=true.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "pranagrid.kafka.enabled", havingValue = "true")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outboxRepo;
    private final ObjectMapper objectMapper;
    private final KafkaProducer<String, String> producer;

    public OutboxRelay(
            OutboxEventRepository outboxRepo,
            ObjectMapper objectMapper,
            @Value("${pranagrid.kafka.brokers:localhost:19092}") String brokers) {
        this.outboxRepo = outboxRepo;
        this.objectMapper = objectMapper;
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, brokers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "1");
        props.put(ProducerConfig.RETRIES_CONFIG, 3);
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);
        this.producer = new KafkaProducer<>(props);
        log.info("Redpanda OutboxRelay enabled for brokers={}", brokers);
    }

    @Scheduled(fixedDelayString = "${pranagrid.kafka.outbox-poll-ms:1000}")
    @Transactional
    public void flushPendingEvents() {
        List<OutboxEvent> pending = outboxRepo.findTop25ByStatusOrderByCreatedAtAsc("PENDING");
        for (OutboxEvent evt : pending) {
            try {
                String json = objectMapper.writeValueAsString(evt.getEnvelopeJson());
                var record = new ProducerRecord<>(evt.getTopic(), evt.getPartitionKey(), json);
                producer.send(record).get(5, TimeUnit.SECONDS);
                evt.markPublished(Instant.now());
                outboxRepo.save(evt);
                log.info("Published outbox event id={} topic={} key={}", evt.getId(), evt.getTopic(), evt.getPartitionKey());
            } catch (Exception ex) {
                log.warn("Failed publishing outbox event id={} topic={}: {}", evt.getId(), evt.getTopic(), ex.getMessage());
                break; // Preserve FIFO ordering per poll batch
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        try {
            producer.close();
        } catch (Exception ignored) {}
    }
}
