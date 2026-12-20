package org.pranagrid.allocation.matching;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MatchingPolicyRepository extends JpaRepository<MatchingPolicy, UUID> {
    Optional<MatchingPolicy> findByPolicyCodeAndVersion(String policyCode, int version);
    Optional<MatchingPolicy> findTopByOrganTypeAndActiveTrueOrderByVersionDesc(String organType);
    List<MatchingPolicy> findAllByOrderByPolicyCodeAscVersionDesc();
}
