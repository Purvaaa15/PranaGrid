package org.pranagrid.allocation.hospital;

import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.outbox.OutboxService;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class HospitalService {

    private final HospitalRepository hospitalRepository;
    private final AuditService auditService;
    private final OutboxService outboxService;

    public HospitalService(HospitalRepository hospitalRepository,
                           AuditService auditService,
                           OutboxService outboxService) {
        this.hospitalRepository = hospitalRepository;
        this.auditService = auditService;
        this.outboxService = outboxService;
    }

    @Transactional
    public Hospital register(HospitalDtos.CreateHospitalRequest req, AuthUser actor) {
        String code = req.code().trim().toUpperCase();
        String license = req.licenseNumber().trim().toUpperCase();
        if (hospitalRepository.existsByCodeIgnoreCase(code)) {
            throw new DomainExceptions.ConflictException("Hospital code already exists: " + code);
        }
        if (hospitalRepository.existsByLicenseNumberIgnoreCase(license)) {
            throw new DomainExceptions.ConflictException("Hospital license number already exists: " + license);
        }

        Hospital hospital = new Hospital(
                UUID.randomUUID(), code, req.name().trim(), req.city().trim(), req.state().trim(),
                req.regionCode().trim().toUpperCase(), req.latitude(), req.longitude(),
                license, req.contactEmail().trim().toLowerCase(), req.transplantCapable(),
                HospitalStatus.PENDING_VERIFICATION, Instant.now()
        );
        Hospital saved = hospitalRepository.save(hospital);

        Map<String, Object> payload = Map.of(
                "hospitalId", saved.getId().toString(),
                "code", saved.getCode(),
                "name", saved.getName(),
                "regionCode", saved.getRegionCode(),
                "status", saved.getStatus().name(),
                "transplantCapable", saved.isTransplantCapable()
        );
        auditService.record("HOSPITAL", saved.getId().toString(), "HOSPITAL_REGISTERED", actor, null, payload);
        outboxService.enqueue("hospital.registered", saved.getId().toString(), null, payload);
        return saved;
    }

    @Transactional
    public Hospital verify(UUID hospitalId, AuthUser actor) {
        Hospital hospital = getById(hospitalId);
        if (hospital.getStatus() == HospitalStatus.VERIFIED || hospital.getStatus() == HospitalStatus.ACTIVE) {
            throw new DomainExceptions.InvalidStateTransitionException("Hospital is already verified/active");
        }
        hospital.verify(actor.userId(), Instant.now());
        Hospital saved = hospitalRepository.save(hospital);
        auditService.record("HOSPITAL", saved.getId().toString(), "HOSPITAL_VERIFIED", actor, null,
                Map.of("code", saved.getCode(), "status", saved.getStatus().name()));
        return saved;
    }

    @Transactional
    public Hospital activate(UUID hospitalId, AuthUser actor) {
        Hospital hospital = getById(hospitalId);
        if (hospital.getStatus() == HospitalStatus.PENDING_VERIFICATION) {
            throw new DomainExceptions.InvalidStateTransitionException("Hospital must be verified before activation");
        }
        hospital.activate(Instant.now());
        Hospital saved = hospitalRepository.save(hospital);
        auditService.record("HOSPITAL", saved.getId().toString(), "HOSPITAL_ACTIVATED", actor, null,
                Map.of("code", saved.getCode(), "status", saved.getStatus().name()));
        return saved;
    }

    @Transactional
    public Hospital suspend(UUID hospitalId, AuthUser actor) {
        Hospital hospital = getById(hospitalId);
        hospital.suspend(Instant.now());
        Hospital saved = hospitalRepository.save(hospital);
        auditService.record("HOSPITAL", saved.getId().toString(), "HOSPITAL_SUSPENDED", actor, null,
                Map.of("code", saved.getCode(), "status", saved.getStatus().name()));
        return saved;
    }

    @Transactional(readOnly = true)
    public Hospital getById(UUID hospitalId) {
        return hospitalRepository.findById(hospitalId)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Hospital not found: " + hospitalId));
    }

    @Transactional(readOnly = true)
    public Page<Hospital> list(HospitalStatus status, Pageable pageable) {
        if (status != null) {
            return hospitalRepository.findByStatus(status, pageable);
        }
        return hospitalRepository.findAll(pageable);
    }
}
