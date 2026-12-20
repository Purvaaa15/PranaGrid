package org.pranagrid.allocation.audit;

import org.pranagrid.allocation.common.CanonicalJsonSerializer;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.security.AuthUser;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only SHA-256 hash-chained audit ledger with Ed25519-signed checkpoints.
 *
 * Hash construction:
 *   payload_hash = SHA256(canonical_payload)
 *   curr_hash    = SHA256(canonical_record + prev_hash)
 *
 * NOTE: A hash chain proves tamper-evidence, NOT fairness by itself. Evaluate fairness
 * alongside the recorded policy version and matching snapshot inputs.
 */
@Service
public class AuditService {

    public static final String GENESIS_HASH = "0".repeat(64);

    private final AuditEventRepository auditEventRepository;
    private final AuditCheckpointRepository checkpointRepository;
    private final AuditChainLock chainLock;
    private final AuditSigner auditSigner;

    public AuditService(AuditEventRepository auditEventRepository,
                        AuditCheckpointRepository checkpointRepository,
                        AuditChainLock chainLock,
                        AuditSigner auditSigner) {
        this.auditEventRepository = auditEventRepository;
        this.checkpointRepository = checkpointRepository;
        this.chainLock = chainLock;
        this.auditSigner = auditSigner;
    }

    @Transactional
    public AuditEvent record(String entityType,
                             String entityId,
                             String operationType,
                             AuthUser actor,
                             String policyVersion,
                             Object payload) {
        chainLock.acquire();

        AuditEvent latest = auditEventRepository.findTopByOrderBySeqNoDesc().orElse(null);
        long nextSeqNo = (latest == null) ? 1L : latest.getSeqNo() + 1L;
        String prevHash = (latest == null) ? GENESIS_HASH : latest.getCurrHash();

        UUID eventId = UUID.randomUUID();
        // Truncate to micros to match PostgreSQL TIMESTAMPTZ precision identically after roundtrip
        Instant occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String correlationId = MDC.get("correlationId");
        String actorId = (actor != null) ? actor.userId().toString() : "system";
        String actorRole = (actor != null) ? actor.role().name() : "SYSTEM";

        String canonicalPayload = CanonicalJsonSerializer.toCanonicalJson(payload != null ? payload : Map.of());
        String payloadHash = CanonicalJsonSerializer.sha256Hex(canonicalPayload);
        String currHash = computeRecordHash(
                nextSeqNo, eventId, entityType, entityId, operationType,
                actorId, actorRole, occurredAt, policyVersion, correlationId, payloadHash, prevHash
        );

        AuditEvent event = new AuditEvent(
                nextSeqNo, eventId, entityType, entityId, operationType,
                actorId, actorRole, occurredAt, policyVersion, correlationId,
                canonicalPayload, payloadHash, prevHash, currHash
        );
        return auditEventRepository.save(event);
    }

    public static String computeRecordHash(long seqNo,
                                           UUID eventId,
                                           String entityType,
                                           String entityId,
                                           String operationType,
                                           String actorId,
                                           String actorRole,
                                           Instant occurredAt,
                                           String policyVersion,
                                           String correlationId,
                                           String payloadHash,
                                           String prevHash) {
        Map<String, Object> canonicalFields = new LinkedHashMap<>();
        canonicalFields.put("actorId", actorId);
        canonicalFields.put("actorRole", actorRole);
        canonicalFields.put("correlationId", correlationId);
        canonicalFields.put("entityId", entityId);
        canonicalFields.put("entityType", entityType);
        canonicalFields.put("eventId", eventId.toString());
        canonicalFields.put("occurredAt", occurredAt.truncatedTo(ChronoUnit.MICROS).toString());
        canonicalFields.put("operationType", operationType);
        canonicalFields.put("payloadHash", payloadHash);
        canonicalFields.put("policyVersion", policyVersion);
        canonicalFields.put("seqNo", seqNo);
        String canonicalRecord = CanonicalJsonSerializer.toCanonicalJson(canonicalFields);
        return CanonicalJsonSerializer.sha256Hex(canonicalRecord + prevHash);
    }

    @Transactional(readOnly = true)
    public AuditDtos.ChainVerificationResult verifyChain() {
        List<AuditEvent> events = auditEventRepository.findAllByOrderBySeqNoAsc();
        List<AuditDtos.ChainVerificationFailure> failures = new ArrayList<>();

        String expectedPrevHash = GENESIS_HASH;
        long expectedSeqNo = 1L;
        String tipHash = GENESIS_HASH;

        for (AuditEvent e : events) {
            // 1. Detect deleted or skipped records (sequence gap)
            if (e.getSeqNo() != expectedSeqNo) {
                failures.add(new AuditDtos.ChainVerificationFailure(
                        e.getSeqNo(), e.getEventId(), "SEQUENCE_GAP",
                        String.valueOf(expectedSeqNo), String.valueOf(e.getSeqNo()),
                        "Missing or reordered audit sequence number(s)"
                ));
            }

            // 2. Detect broken chain link (reordered or upstream tampered)
            if (!expectedPrevHash.equals(e.getPrevHash())) {
                failures.add(new AuditDtos.ChainVerificationFailure(
                        e.getSeqNo(), e.getEventId(), "PREV_HASH_MISMATCH",
                        expectedPrevHash, e.getPrevHash(),
                        "Record previous hash does not match preceding record hash"
                ));
            }

            // 3. Detect payload tampering
            String recomputedPayloadHash = CanonicalJsonSerializer.sha256Hex(e.getCanonicalPayload());
            if (!recomputedPayloadHash.equals(e.getPayloadHash())) {
                failures.add(new AuditDtos.ChainVerificationFailure(
                        e.getSeqNo(), e.getEventId(), "PAYLOAD_HASH_MISMATCH",
                        recomputedPayloadHash, e.getPayloadHash(),
                        "Stored canonical payload has been modified"
                ));
            }

            // 4. Detect record metadata or curr_hash tampering
            String recomputedCurrHash = computeRecordHash(
                    e.getSeqNo(), e.getEventId(), e.getEntityType(), e.getEntityId(),
                    e.getOperationType(), e.getActorId(), e.getActorRole(), e.getOccurredAt(),
                    e.getPolicyVersion(), e.getCorrelationId(), e.getPayloadHash(), e.getPrevHash()
            );
            if (!recomputedCurrHash.equals(e.getCurrHash())) {
                failures.add(new AuditDtos.ChainVerificationFailure(
                        e.getSeqNo(), e.getEventId(), "CURR_HASH_MISMATCH",
                        recomputedCurrHash, e.getCurrHash(),
                        "Computed record hash does not match stored curr_hash"
                ));
            }

            expectedPrevHash = e.getCurrHash();
            expectedSeqNo = e.getSeqNo() + 1L;
            tipHash = e.getCurrHash();
        }

        return new AuditDtos.ChainVerificationResult(
                failures.isEmpty(),
                events.size(),
                GENESIS_HASH,
                tipHash,
                failures,
                Instant.now(),
                "Hash chain verification proves tamper-evidence against modification, deletion, or reordering; "
                        + "fairness must be evaluated separately against policy rules and matching inputs."
        );
    }

    @Transactional
    public AuditCheckpoint createCheckpoint(AuthUser actor) {
        AuditEvent latest = auditEventRepository.findTopByOrderBySeqNoDesc()
                .orElseThrow(() -> new DomainExceptions.InvalidStateTransitionException("Cannot checkpoint an empty audit ledger"));

        AuditDtos.ChainVerificationResult check = verifyChain();
        if (!check.valid()) {
            throw new DomainExceptions.InvalidStateTransitionException(
                    "Refusing to sign checkpoint: audit chain integrity check failed with " + check.failures().size() + " error(s)");
        }

        long fromSeq = 1L;
        long toSeq = latest.getSeqNo();
        long count = check.totalRecordsChecked();
        String msg = AuditSigner.checkpointMessage(fromSeq, toSeq, count, latest.getCurrHash());
        String signature = auditSigner.sign(msg);

        AuditCheckpoint checkpoint = new AuditCheckpoint(
                UUID.randomUUID(),
                fromSeq,
                toSeq,
                latest.getCurrHash(),
                count,
                auditSigner.getKeyId(),
                AuditSigner.ALGORITHM,
                signature,
                auditSigner.getPublicKeyBase64(),
                actor.userId(),
                Instant.now()
        );
        return checkpointRepository.save(checkpoint);
    }

    @Transactional(readOnly = true)
    public AuditDtos.CheckpointVerificationResult verifyCheckpoint(UUID checkpointId) {
        AuditCheckpoint cp = checkpointRepository.findById(checkpointId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Audit checkpoint not found: " + checkpointId));

        String msg = AuditSigner.checkpointMessage(cp.getFromSeqNo(), cp.getToSeqNo(), cp.getRecordCount(), cp.getTipHash());
        boolean sigValid = auditSigner.verify(msg, cp.getSignatureBase64(), cp.getPublicKeyBase64());

        String currentHashAtSeq = auditEventRepository.findById(cp.getToSeqNo())
                .map(AuditEvent::getCurrHash)
                .orElse(null);
        boolean tipMatches = cp.getTipHash().equals(currentHashAtSeq);

        return new AuditDtos.CheckpointVerificationResult(
                cp.getId(), sigValid, tipMatches, cp.getTipHash(), currentHashAtSeq, Instant.now()
        );
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listEvents(Pageable pageable) {
        return auditEventRepository.findAllByOrderBySeqNoDesc(pageable);
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listByEntity(String entityType, String entityId, Pageable pageable) {
        return auditEventRepository.findByEntityTypeAndEntityIdOrderBySeqNoAsc(entityType, entityId, pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditCheckpoint> listCheckpoints() {
        return checkpointRepository.findAllByOrderByToSeqNoDesc();
    }
}
