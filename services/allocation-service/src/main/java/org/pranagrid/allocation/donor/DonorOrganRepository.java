package org.pranagrid.allocation.donor;

import org.pranagrid.allocation.recipient.OrganType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DonorOrganRepository extends JpaRepository<DonorOrgan, UUID> {
    boolean existsByDonorCodeIgnoreCase(String donorCode);
    Page<DonorOrgan> findByStatus(DonorOrganStatus status, Pageable pageable);
    Page<DonorOrgan> findByOrganTypeAndStatus(OrganType organType, DonorOrganStatus status, Pageable pageable);
}
