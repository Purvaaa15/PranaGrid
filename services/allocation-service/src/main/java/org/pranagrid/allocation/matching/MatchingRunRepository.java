package org.pranagrid.allocation.matching;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MatchingRunRepository extends JpaRepository<MatchingRun, UUID> {
    List<MatchingRun> findByDonorOrganIdOrderByExecutedAtDesc(UUID donorOrganId);
}
