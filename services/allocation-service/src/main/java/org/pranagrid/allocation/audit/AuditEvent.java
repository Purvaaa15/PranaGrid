package org.pranagrid.allocation.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_events")
public class AuditEvent {

    @Id
    @Column(name = "seq_no")
    private Long seqNo;

    @Column(name = "event_id", nullable = false, unique = true)
    private UUID eventId;

    @Column(name = "entity_type", nullable = false, length = 64)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 100)
    private String entityId;

    @Column(name = "operation_type", nullable = false, length = 64)
    private String operationType;

    @Column(name = "actor_id", nullable = false, length = 100)
    private String actorId;

    @Column(name = "actor_role", nullable = false, length = 40)
    private String actorRole;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "policy_version", length = 80)
    private String policyVersion;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "canonical_payload", nullable = false, columnDefinition = "TEXT")
    private String canonicalPayload;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "prev_hash", nullable = false, length = 64)
    private String prevHash;

    @Column(name = "curr_hash", nullable = false, length = 64)
    private String currHash;

    protected AuditEvent() {}

    public AuditEvent(Long seqNo, UUID eventId, String entityType, String entityId,
                      String operationType, String actorId, String actorRole,
                      Instant occurredAt, String policyVersion, String correlationId,
                      String canonicalPayload, String payloadHash, String prevHash, String currHash) {
        this.seqNo = seqNo;
        this.eventId = eventId;
        this.entityType = entityType;
        this.entityId = entityId;
        this.operationType = operationType;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.occurredAt = occurredAt;
        this.policyVersion = policyVersion;
        this.correlationId = correlationId;
        this.canonicalPayload = canonicalPayload;
        this.payloadHash = payloadHash;
        this.prevHash = prevHash;
        this.currHash = currHash;
    }

    public Long getSeqNo() { return seqNo; }
    public UUID getEventId() { return eventId; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public String getOperationType() { return operationType; }
    public String getActorId() { return actorId; }
    public String getActorRole() { return actorRole; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getPolicyVersion() { return policyVersion; }
    public String getCorrelationId() { return correlationId; }
    public String getCanonicalPayload() { return canonicalPayload; }
    public String getPayloadHash() { return payloadHash; }
    public String getPrevHash() { return prevHash; }
    public String getCurrHash() { return currHash; }
}
