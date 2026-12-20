package org.pranagrid.allocation.audit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuditDtos {

    private AuditDtos() {}

    public record AuditEventResponse(
            long seqNo,
            UUID eventId,
            String entityType,
            String entityId,
            String operationType,
            String actorId,
            String actorRole,
            Instant occurredAt,
            String policyVersion,
            String correlationId,
            String canonicalPayload,
            String payloadHash,
            String prevHash,
            String currHash
    ) {
        public static AuditEventResponse from(AuditEvent e) {
            return new AuditEventResponse(
                    e.getSeqNo(), e.getEventId(), e.getEntityType(), e.getEntityId(),
                    e.getOperationType(), e.getActorId(), e.getActorRole(), e.getOccurredAt(),
                    e.getPolicyVersion(), e.getCorrelationId(), e.getCanonicalPayload(),
                    e.getPayloadHash(), e.getPrevHash(), e.getCurrHash()
            );
        }
    }

    public record ChainVerificationFailure(
            long seqNo,
            UUID eventId,
            String failureType,
            String expected,
            String actual,
            String details
    ) {}

    public record ChainVerificationResult(
            boolean valid,
            long totalRecordsChecked,
            String genesisHash,
            String tipHash,
            List<ChainVerificationFailure> failures,
            Instant verifiedAt,
            String note
    ) {}

    public record CheckpointResponse(
            UUID id,
            long fromSeqNo,
            long toSeqNo,
            String tipHash,
            long recordCount,
            String keyId,
            String algorithm,
            String signatureBase64,
            String publicKeyBase64,
            UUID createdBy,
            Instant createdAt
    ) {
        public static CheckpointResponse from(AuditCheckpoint c) {
            return new CheckpointResponse(
                    c.getId(), c.getFromSeqNo(), c.getToSeqNo(), c.getTipHash(),
                    c.getRecordCount(), c.getKeyId(), c.getAlgorithm(),
                    c.getSignatureBase64(), c.getPublicKeyBase64(), c.getCreatedBy(), c.getCreatedAt()
            );
        }
    }

    public record CheckpointVerificationResult(
            UUID checkpointId,
            boolean signatureValid,
            boolean ledgerTipMatches,
            String storedTipHash,
            String currentTipAtSeq,
            Instant verifiedAt
    ) {}
}
