package org.pranagrid.allocation.waitlist;

import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.outbox.OutboxService;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.recipient.Recipient;
import org.pranagrid.allocation.recipient.RecipientService;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.security.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class WaitlistService {

    private final WaitlistRepository waitlistRepository;
    private final RecipientService recipientService;
    private final AuditService auditService;
    private final OutboxService outboxService;

    public WaitlistService(WaitlistRepository waitlistRepository,
                           RecipientService recipientService,
                           AuditService auditService,
                           OutboxService outboxService) {
        this.waitlistRepository = waitlistRepository;
        this.recipientService = recipientService;
        this.auditService = auditService;
        this.outboxService = outboxService;
    }

    @Transactional
    public WaitlistEntry add(WaitlistDtos.AddToWaitlistRequest req, AuthUser actor) {
        Recipient recipient = recipientService.getById(req.recipientId());
        if (actor.role() == Role.HOSPITAL_COORDINATOR
                && actor.hospitalId() != null
                && !actor.hospitalId().equals(recipient.getHospitalId())) {
            throw new DomainExceptions.ForbiddenOperationException("Cannot add another hospital's recipient to waitlist");
        }
        if (waitlistRepository.existsByRecipientId(recipient.getId())) {
            throw new DomainExceptions.ConflictException("Recipient is already on the waitlist");
        }
        int urgency = req.urgencyLevel() != null ? req.urgencyLevel() : recipient.getClinicalUrgency();
        Instant now = Instant.now();
        Instant listedAt = req.listedAt() != null ? req.listedAt() : now;

        WaitlistEntry entry = new WaitlistEntry(
                UUID.randomUUID(), recipient.getId(), recipient.getHospitalId(),
                recipient.getOrganNeeded(), urgency, WaitlistStatus.ACTIVE, listedAt, now, req.reason()
        );
        WaitlistEntry saved = waitlistRepository.save(entry);
        publishUpdate(saved, "WAITLIST_ENTRY_ADDED", actor);
        return saved;
    }

    @Transactional
    public WaitlistEntry update(UUID entryId, WaitlistDtos.UpdateWaitlistRequest req, AuthUser actor) {
        WaitlistEntry entry = getById(entryId);
        if (actor.role() == Role.HOSPITAL_COORDINATOR
                && actor.hospitalId() != null
                && !actor.hospitalId().equals(entry.getHospitalId())) {
            throw new DomainExceptions.ForbiddenOperationException("Cannot update another hospital's waitlist entry");
        }
        if (entry.getStatus() == WaitlistStatus.ALLOCATED) {
            throw new DomainExceptions.InvalidStateTransitionException("Cannot modify an already allocated waitlist entry");
        }
        entry.update(req.urgencyLevel(), req.status(), req.reason(), Instant.now());
        WaitlistEntry saved = waitlistRepository.save(entry);
        publishUpdate(saved, "WAITLIST_ENTRY_UPDATED", actor);
        return saved;
    }

    @Transactional(readOnly = true)
    public WaitlistEntry getById(UUID id) {
        return waitlistRepository.findById(id)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Waitlist entry not found: " + id));
    }

    @Transactional(readOnly = true)
    public Page<WaitlistEntry> list(OrganType organType, WaitlistStatus status, Pageable pageable) {
        if (organType != null && status != null) {
            return waitlistRepository.findByOrganTypeAndStatus(organType, status, pageable);
        }
        if (status != null) {
            return waitlistRepository.findByStatus(status, pageable);
        }
        return waitlistRepository.findAll(pageable);
    }

    private void publishUpdate(WaitlistEntry entry, String operation, AuthUser actor) {
        Map<String, Object> payload = Map.of(
                "waitlistEntryId", entry.getId().toString(),
                "recipientId", entry.getRecipientId().toString(),
                "hospitalId", entry.getHospitalId().toString(),
                "organType", entry.getOrganType().name(),
                "urgencyLevel", entry.getUrgencyLevel(),
                "status", entry.getStatus().name()
        );
        auditService.record("WAITLIST_ENTRY", entry.getId().toString(), operation, actor, null, payload);
        outboxService.enqueue("waitlist.updated", entry.getId().toString(), null, payload);
    }
}
