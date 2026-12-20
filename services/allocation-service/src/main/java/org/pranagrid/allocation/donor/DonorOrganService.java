package org.pranagrid.allocation.donor;

import org.pranagrid.allocation.audit.AuditService;
import org.pranagrid.allocation.common.DomainExceptions;
import org.pranagrid.allocation.hospital.HospitalService;
import org.pranagrid.allocation.recipient.OrganType;
import org.pranagrid.allocation.security.AuthUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DonorOrganService {

    private final DonorOrganRepository donorOrganRepository;
    private final HospitalService hospitalService;
    private final AuditService auditService;

    public DonorOrganService(DonorOrganRepository donorOrganRepository,
                             HospitalService hospitalService,
                             AuditService auditService) {
        this.donorOrganRepository = donorOrganRepository;
        this.hospitalService = hospitalService;
        this.auditService = auditService;
    }

    @Transactional
    public DonorOrgan register(DonorOrganDtos.CreateDonorOrganRequest req, AuthUser actor) {
        hospitalService.getById(req.retrievalHospitalId());
        String code = req.donorCode().trim().toUpperCase();
        if (donorOrganRepository.existsByDonorCodeIgnoreCase(code)) {
            throw new DomainExceptions.ConflictException("Donor organ code already exists: " + code);
        }
        List<String> hla = req.hlaAlleles() == null ? List.of() : req.hlaAlleles().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toUpperCase())
                .distinct()
                .sorted()
                .toList();
        boolean synthetic = req.syntheticData() == null || req.syntheticData();

        DonorOrgan donor = new DonorOrgan(
                UUID.randomUUID(), code, req.retrievalHospitalId(), req.organType(),
                req.bloodGroup(), hla, req.retrievedAt(), req.coldIschemiaDeadline(),
                synthetic, req.notes(), Instant.now()
        );
        DonorOrgan saved = donorOrganRepository.save(donor);

        auditService.record("DONOR_ORGAN", saved.getId().toString(), "DONOR_ORGAN_REGISTERED", actor, null,
                Map.of(
                        "donorCode", saved.getDonorCode(),
                        "retrievalHospitalId", saved.getRetrievalHospitalId().toString(),
                        "organType", saved.getOrganType().name(),
                        "bloodGroup", saved.getBloodGroup().getLabel(),
                        "syntheticData", saved.isSyntheticData()
                ));
        return saved;
    }

    @Transactional(readOnly = true)
    public DonorOrgan getById(UUID id) {
        return donorOrganRepository.findById(id)
                .orElseThrow(() -> new DomainExceptions.NotFoundException("Donor organ not found: " + id));
    }

    @Transactional(readOnly = true)
    public Page<DonorOrgan> list(OrganType organType, DonorOrganStatus status, Pageable pageable) {
        if (organType != null && status != null) {
            return donorOrganRepository.findByOrganTypeAndStatus(organType, status, pageable);
        }
        if (status != null) {
            return donorOrganRepository.findByStatus(status, pageable);
        }
        return donorOrganRepository.findAll(pageable);
    }
}
