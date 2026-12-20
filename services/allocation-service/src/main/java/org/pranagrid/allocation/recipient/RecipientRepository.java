package org.pranagrid.allocation.recipient;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RecipientRepository extends JpaRepository<Recipient, UUID> {
    boolean existsBySyntheticMrnIgnoreCase(String syntheticMrn);
    Page<Recipient> findByHospitalId(UUID hospitalId, Pageable pageable);
}
