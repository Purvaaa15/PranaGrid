package org.pranagrid.allocation.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.security.Role;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuditServiceTest {

    private List<AuditEvent> store;
    private AuditEventRepository eventRepo;
    private AuditCheckpointRepository checkpointRepo;
    private AuditService auditService;
    private AuthUser admin;

    @BeforeEach
    void setUp() {
        store = new ArrayList<>();
        eventRepo = mock(AuditEventRepository.class);
        checkpointRepo = mock(AuditCheckpointRepository.class);
        AuditChainLock noOpLock = () -> {};
        AuditSigner signer = new AuditSigner("", "", "test-ed25519-v1");

        when(eventRepo.save(any(AuditEvent.class))).thenAnswer(inv -> {
            AuditEvent e = inv.getArgument(0);
            store.add(e);
            return e;
        });
        when(eventRepo.findTopByOrderBySeqNoDesc()).thenAnswer(inv ->
                store.stream().max(Comparator.comparingLong(AuditEvent::getSeqNo)));
        when(eventRepo.findAllByOrderBySeqNoAsc()).thenAnswer(inv ->
                store.stream().sorted(Comparator.comparingLong(AuditEvent::getSeqNo)).toList());
        when(eventRepo.findById(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            return store.stream().filter(e -> e.getSeqNo() == id).findFirst();
        });
        when(eventRepo.findAllByOrderBySeqNoDesc(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(store));

        when(checkpointRepo.save(any(AuditCheckpoint.class))).thenAnswer(inv -> inv.getArgument(0));
        when(checkpointRepo.findById(any(UUID.class))).thenReturn(Optional.empty());

        auditService = new AuditService(eventRepo, checkpointRepo, noOpLock, signer);
        admin = new AuthUser(UUID.randomUUID(), "admin@pranagrid.local", Role.SUPER_ADMIN, null);
    }

    @Test
    void buildsValidHashChainAndSignedCheckpoint() {
        var e1 = auditService.record("HOSPITAL", "h1", "HOSPITAL_REGISTERED", admin, null, Map.of("b", 2, "a", 1));
        var e2 = auditService.record("ALLOCATION", "a1", "ALLOCATION_PROPOSED", admin, "DEV_DEMO_POLICY:v1", Map.of("status", "PENDING_APPROVAL"));
        var e3 = auditService.record("ALLOCATION", "a1", "ALLOCATION_APPROVED", admin, "DEV_DEMO_POLICY:v1", Map.of("status", "APPROVED"));

        assertEquals(AuditService.GENESIS_HASH, e1.getPrevHash());
        assertEquals(e1.getCurrHash(), e2.getPrevHash());
        assertEquals(e2.getCurrHash(), e3.getPrevHash());

        var verify = auditService.verifyChain();
        assertTrue(verify.valid());
        assertEquals(3, verify.totalRecordsChecked());
        assertEquals(e3.getCurrHash(), verify.tipHash());
        assertTrue(verify.failures().isEmpty());

        AuditCheckpoint cp = auditService.createCheckpoint(admin);
        when(checkpointRepo.findById(cp.getId())).thenReturn(Optional.of(cp));
        var cpVerify = auditService.verifyCheckpoint(cp.getId());
        assertTrue(cpVerify.signatureValid());
        assertTrue(cpVerify.ledgerTipMatches());
    }

    @Test
    void detectsModifiedPayload() {
        auditService.record("HOSPITAL", "h1", "HOSPITAL_REGISTERED", admin, null, Map.of("name", "Original"));
        AuditEvent e2 = auditService.record("ALLOCATION", "a1", "ALLOCATION_APPROVED", admin, "DEV_DEMO_POLICY:v1", Map.of("status", "APPROVED"));

        AuditEvent tampered = new AuditEvent(
                e2.getSeqNo(), e2.getEventId(), e2.getEntityType(), e2.getEntityId(),
                e2.getOperationType(), e2.getActorId(), e2.getActorRole(), e2.getOccurredAt(),
                e2.getPolicyVersion(), e2.getCorrelationId(),
                "{\"status\":\"TAMPERED\"}", // modified payload
                e2.getPayloadHash(), e2.getPrevHash(), e2.getCurrHash()
        );
        store.set(1, tampered);

        var verify = auditService.verifyChain();
        assertFalse(verify.valid());
        assertTrue(verify.failures().stream().anyMatch(f -> "PAYLOAD_HASH_MISMATCH".equals(f.failureType())));
    }

    @Test
    void detectsDeletedRecordViaSequenceGapAndBrokenPrevHash() {
        auditService.record("HOSPITAL", "h1", "OP1", admin, null, Map.of("k", 1));
        auditService.record("HOSPITAL", "h2", "OP2", admin, null, Map.of("k", 2));
        auditService.record("HOSPITAL", "h3", "OP3", admin, null, Map.of("k", 3));

        // Simulate rogue deletion of record #2
        store.remove(1);

        var verify = auditService.verifyChain();
        assertFalse(verify.valid());
        assertTrue(verify.failures().stream().anyMatch(f -> "SEQUENCE_GAP".equals(f.failureType())));
        assertTrue(verify.failures().stream().anyMatch(f -> "PREV_HASH_MISMATCH".equals(f.failureType())));
    }
}
