package org.pranagrid.allocation.allocation;

import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.donor.DonorOrgan;
import org.pranagrid.allocation.donor.DonorOrganRepository;
import org.pranagrid.allocation.donor.DonorOrganStatus;
import org.pranagrid.allocation.matching.MatchingRun;
import org.pranagrid.allocation.matching.MatchingService;
import org.pranagrid.allocation.outbox.OutboxService;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.waitlist.WaitlistEntry;
import org.pranagrid.allocation.waitlist.WaitlistRepository;
import org.pranagrid.allocation.waitlist.WaitlistStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AllocationService {

    private final AllocationRepository allocationRepository;
    private final MatchingService matchingService;
    private final DonorOrganRepository donorOrganRepository;
    private final WaitlistRepository waitlistRepository;
    private final AuditService auditService;
    private final OutboxService outboxService;

    public AllocationService(AllocationRepository allocationRepository,
                             MatchingService matchingService,
                             DonorOrganRepository donorOrganRepository,
                             WaitlistRepository waitlistRepository,
                             AuditService auditService,
                             OutboxService outboxService) {
        this.allocationRepository = allocationRepository;
        this.matchingService = matchingService;
        this.donorOrganRepository = donorOrganRepository;
        this.waitlistRepository = waitlistRepository;
        this.auditService = auditService;
        this.outboxService = outboxService;
    }

    @Transactional
    public Allocation propose(AllocationDtos.ProposeAllocationRequest req, AuthUser actor) {
        MatchingRun run = matchingService.getRun(req.matchingRunId());
        DonorOrgan donor = donorOrganRepository.findById(run.getDonorOrganId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Donor organ not found"));
        if (donor.getStatus() != DonorOrganStatus.AVAILABLE) {
            throw new DomainExceptions.InvalidStateTransitionException(
                    "Donor organ is not AVAILABLE (current status: " + donor.getStatus() + ")");
        }

        WaitlistEntry entry = waitlistRepository.findById(req.waitlistEntryId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Waitlist entry not found"));
        if (entry.getStatus() != WaitlistStatus.ACTIVE) {
            throw new DomainExceptions.InvalidStateTransitionException(
                    "Waitlist entry is not ACTIVE (current status: " + entry.getStatus() + ")");
        }

        Map<String, Object> explanation = findCandidateExplanation(run, entry.getId());
        if (explanation == null) {
            throw new DomainExceptions.ValidationException(
                    "Waitlist entry " + entry.getId() + " was not an eligible candidate in matching run " + run.getId());
        }

        Instant now = Instant.now();
        String caseId = "CASE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Allocation allocation = new Allocation(
                UUID.randomUUID(), caseId, donor.getId(), entry.getRecipientId(),
                entry.getId(), entry.getHospitalId(), run.getId(),
                run.getPolicyCode(), run.getPolicyVersion(), actor.userId(), now, explanation
        );
        donor.setStatus(DonorOrganStatus.RESERVED_PENDING_APPROVAL, now);
        entry.setStatus(WaitlistStatus.MATCHED_PENDING_APPROVAL, "Pending human approval for " + caseId, now);

        donorOrganRepository.save(donor);
        waitlistRepository.save(entry);
        Allocation saved = allocationRepository.save(allocation);

        String policyTag = run.getPolicyCode() + ":v" + run.getPolicyVersion();
        Map<String, Object> payload = Map.of(
                "allocationId", saved.getId().toString(),
                "caseId", saved.getCaseId(),
                "donorOrganId", donor.getId().toString(),
                "recipientId", entry.getRecipientId().toString(),
                "receivingHospitalId", entry.getHospitalId().toString(),
                "matchingRunId", run.getId().toString(),
                "status", saved.getStatus().name()
        );
        auditService.record("ALLOCATION", saved.getId().toString(), "ALLOCATION_PROPOSED", actor, policyTag, payload);
        outboxService.enqueue("allocation.approval_required", saved.getCaseId(), saved.getCaseId(), payload);
        return saved;
    }

    @Transactional
    public Allocation approve(UUID allocationId, AllocationDtos.DecisionRequest req, AuthUser actor) {
        Allocation allocation = getById(allocationId);
        if (allocation.getStatus() != AllocationStatus.PENDING_APPROVAL) {
            throw new DomainExceptions.InvalidStateTransitionException(
                    "Only PENDING_APPROVAL allocations can be approved (current: " + allocation.getStatus() + ")");
        }
        Instant now = Instant.now();
        DonorOrgan donor = donorOrganRepository.findById(allocation.getDonorOrganId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Donor organ not found"));
        WaitlistEntry entry = waitlistRepository.findById(allocation.getWaitlistEntryId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Waitlist entry not found"));

        allocation.decide(AllocationStatus.APPROVED, actor.userId(), req.rationale().trim(), now);
        donor.setStatus(DonorOrganStatus.ALLOCATED, now);
        entry.setStatus(WaitlistStatus.ALLOCATED, "Approved under case " + allocation.getCaseId(), now);

        donorOrganRepository.save(donor);
        waitlistRepository.save(entry);
        Allocation saved = allocationRepository.save(allocation);

        String policyTag = saved.getPolicyCode() + ":v" + saved.getPolicyVersion();
        Map<String, Object> payload = Map.of(
                "allocationId", saved.getId().toString(),
                "caseId", saved.getCaseId(),
                "donorOrganId", donor.getId().toString(),
                "recipientId", saved.getRecipientId().toString(),
                "retrievalHospitalId", donor.getRetrievalHospitalId().toString(),
                "receivingHospitalId", saved.getReceivingHospitalId().toString(),
                "organType", donor.getOrganType().name(),
                "decisionRationale", saved.getDecisionRationale(),
                "status", saved.getStatus().name()
        );
        auditService.record("ALLOCATION", saved.getId().toString(), "ALLOCATION_APPROVED", actor, policyTag, payload);
        outboxService.enqueue("organ.allocated", saved.getCaseId(), saved.getCaseId(), payload);
        return saved;
    }

    @Transactional
    public Allocation reject(UUID allocationId, AllocationDtos.DecisionRequest req, AuthUser actor) {
        Allocation allocation = getById(allocationId);
        if (allocation.getStatus() != AllocationStatus.PENDING_APPROVAL) {
            throw new DomainExceptions.InvalidStateTransitionException(
                    "Only PENDING_APPROVAL allocations can be rejected (current: " + allocation.getStatus() + ")");
        }
        Instant now = Instant.now();
        DonorOrgan donor = donorOrganRepository.findById(allocation.getDonorOrganId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Donor organ not found"));
        WaitlistEntry entry = waitlistRepository.findById(allocation.getWaitlistEntryId())
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Waitlist entry not found"));

        allocation.decide(AllocationStatus.REJECTED, actor.userId(), req.rationale().trim(), now);
        donor.setStatus(DonorOrganStatus.AVAILABLE, now);
        entry.setStatus(WaitlistStatus.ACTIVE, "Returned to waitlist after rejection of " + allocation.getCaseId(), now);

        donorOrganRepository.save(donor);
        waitlistRepository.save(entry);
        Allocation saved = allocationRepository.save(allocation);

        String policyTag = saved.getPolicyCode() + ":v" + saved.getPolicyVersion();
        auditService.record("ALLOCATION", saved.getId().toString(), "ALLOCATION_REJECTED", actor, policyTag,
                Map.of(
                        "caseId", saved.getCaseId(),
                        "decisionRationale", saved.getDecisionRationale(),
                        "status", saved.getStatus().name()
                ));
        return saved;
    }

    @Transactional(readOnly = true)
    public Allocation getById(UUID id) {
        return allocationRepository.findById(id)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Allocation not found: " + id));
    }

    @Transactional(readOnly = true)
    public Page<Allocation> list(AllocationStatus status, Pageable pageable) {
        if (status != null) {
            return allocationRepository.findByStatus(status, pageable);
        }
        return allocationRepository.findAll(pageable);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> findCandidateExplanation(MatchingRun run, UUID waitlistEntryId) {
        Object ranked = run.getResultJson().get("rankedEligible");
        if (ranked instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map
                        && waitlistEntryId.toString().equals(String.valueOf(map.get("waitlistEntryId")))) {
                    return (Map<String, Object>) map;
                }
            }
        }
        return null;
    }
}
