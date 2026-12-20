package org.pranagrid.allocation.waitlist;

import org.pranagrid.allocation.recipient.OrganType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WaitlistRepository extends JpaRepository<WaitlistEntry, UUID> {
    boolean existsByRecipientId(UUID recipientId);
    List<WaitlistEntry> findByOrganTypeAndStatusOrderByListedAtAscIdAsc(OrganType organType, WaitlistStatus status);
    Page<WaitlistEntry> findByOrganTypeAndStatus(OrganType organType, WaitlistStatus status, Pageable pageable);
    Page<WaitlistEntry> findByStatus(WaitlistStatus status, Pageable pageable);
}
