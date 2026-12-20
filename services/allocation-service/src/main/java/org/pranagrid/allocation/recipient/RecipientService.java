package org.pranagrid.allocation.recipient;

import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.hospital.HospitalService;
import org.pranagrid.allocation.security.AuthUser;
import org.pranagrid.allocation.security.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class RecipientService {

    private final RecipientRepository recipientRepository;
    private final HospitalService hospitalService;
    private final AuditService auditService;

    public RecipientService(RecipientRepository recipientRepository,
                            HospitalService hospitalService,
                            AuditService auditService) {
        this.recipientRepository = recipientRepository;
        this.hospitalService = hospitalService;
        this.auditService = auditService;
    }

    @Transactional
    public Recipient register(RecipientDtos.CreateRecipientRequest req, AuthUser actor) {
        enforceHospitalScope(actor, req.hospitalId());
        hospitalService.getById(req.hospitalId());

        String mrn = req.syntheticMrn().trim().toUpperCase();
        if (recipientRepository.existsBySyntheticMrnIgnoreCase(mrn)) {
            throw new DomainExceptions.ConflictException("Recipient synthetic MRN already exists: " + mrn);
        }
        List<String> normalizedHla = normalizeHla(req.hlaAlleles());
        boolean pediatric = req.pediatricPriority() || req.ageYears() < 18;

        Recipient recipient = new Recipient(
                UUID.randomUUID(), mrn, req.hospitalId(), req.organNeeded(),
                req.bloodGroup(), normalizedHla, req.ageYears(), pediatric,
                req.clinicalUrgency(), req.medicallyEligible(), req.eligibilityNotes(), Instant.now()
        );
        Recipient saved = recipientRepository.save(recipient);

        auditService.record("RECIPIENT", saved.getId().toString(), "RECIPIENT_REGISTERED", actor, null,
                Map.of(
                        "syntheticMrn", saved.getSyntheticMrn(),
                        "hospitalId", saved.getHospitalId().toString(),
                        "organNeeded", saved.getOrganNeeded().name(),
                        "bloodGroup", saved.getBloodGroup().getLabel(),
                        "medicallyEligible", saved.isMedicallyEligible()
                ));
        return saved;
    }

    @Transactional
    public Recipient updateEligibility(UUID recipientId, RecipientDtos.UpdateEligibilityRequest req, AuthUser actor) {
        Recipient recipient = getById(recipientId);
        enforceHospitalScope(actor, recipient.getHospitalId());
        recipient.updateEligibility(req.clinicalUrgency(), req.medicallyEligible(), req.eligibilityNotes(), Instant.now());
        Recipient saved = recipientRepository.save(recipient);
        auditService.record("RECIPIENT", saved.getId().toString(), "RECIPIENT_ELIGIBILITY_UPDATED", actor, null,
                Map.of(
                        "clinicalUrgency", saved.getClinicalUrgency(),
                        "medicallyEligible", saved.isMedicallyEligible()
                ));
        return saved;
    }

    @Transactional(readOnly = true)
    public Recipient getById(UUID recipientId) {
        return recipientRepository.findById(recipientId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Recipient not found: " + recipientId));
    }

    @Transactional(readOnly = true)
    public Page<Recipient> list(AuthUser actor, UUID hospitalFilter, Pageable pageable) {
        if (actor.role() == Role.HOSPITAL_COORDINATOR && actor.hospitalId() != null) {
            return recipientRepository.findByHospitalId(actor.hospitalId(), pageable);
        }
        if (hospitalFilter != null) {
            return recipientRepository.findByHospitalId(hospitalFilter, pageable);
        }
        return recipientRepository.findAll(pageable);
    }

    private void enforceHospitalScope(AuthUser actor, UUID targetHospitalId) {
        if (actor.role() == Role.HOSPITAL_COORDINATOR
                && actor.hospitalId() != null
                && !actor.hospitalId().equals(targetHospitalId)) {
            throw new DomainExceptions.ForbiddenOperationException(
                    "Hospital coordinator cannot manage recipients for a different hospital");
        }
    }

    private List<String> normalizeHla(List<String> alleles) {
        if (alleles == null) {
            return List.of();
        }
        return alleles.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toUpperCase())
                .distinct()
                .sorted()
                .toList();
    }
}
