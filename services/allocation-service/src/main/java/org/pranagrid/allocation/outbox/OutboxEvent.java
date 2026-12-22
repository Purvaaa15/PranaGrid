package org.pranagrid.allocation.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    @Id
    private UUID id;

    @Column(nullable = false, length = 100)
    private String topic;

    @Column(name = "partition_key", nullable = false, length = 100)
    private String partitionKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "envelope_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> envelopeJson;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected OutboxEvent() {}

    public OutboxEvent(UUID id, String topic, String partitionKey,
                       Map<String, Object> envelopeJson, String status, Instant createdAt) {
        this.id = id;
        this.topic = topic;
        this.partitionKey = partitionKey;
        this.envelopeJson = envelopeJson;
        this.status = status;
        this.createdAt = createdAt;
    }

    public void markPublished(Instant now) {
        this.status = "PUBLISHED";
        this.publishedAt = now;
    }

    public UUID getId() { return id; }
    public String getTopic() { return topic; }
    public String getPartitionKey() { return partitionKey; }
    public Map<String, Object> getEnvelopeJson() { return envelopeJson; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
}
