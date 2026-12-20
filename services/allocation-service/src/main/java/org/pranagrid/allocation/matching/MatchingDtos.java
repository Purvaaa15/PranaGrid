package org.pranagrid.allocation.matching;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MatchingDtos {

    private MatchingDtos() {}

    public record RunMatchingRequest(
            @NotNull UUID donorOrganId,
            String policyCode,
            Integer policyVersion
    ) {}

    public record CreatePolicyRequest(
            @NotBlank String policyCode,
            int version,
            @NotBlank String organType,
            @NotBlank String clinicalValidationStatus,
            @NotBlank String disclaimer,
            @NotNull Map<String, Object> rulesJson
    ) {}

    public record MatchingRunResponse(
            UUID runId,
            UUID donorOrganId,
            String policyCode,
            int policyVersion,
            String clinicalValidationStatus,
            String disclaimer,
            String inputSnapshotHash,
            int totalCandidates,
            int eligibleCount,
            int disqualifiedCount,
            List<MatchingEngine.CandidateEvaluation> rankedEligible,
            List<MatchingEngine.CandidateEvaluation> disqualified,
            Instant executedAt
    ) {}

    public record ReproductionVerificationResponse(
            UUID runId,
            boolean deterministicMatch,
            String storedSnapshotHash,
            String recomputedSnapshotHash,
            String storedResultHash,
            String recomputedResultHash,
            Instant verifiedAt
    ) {}

    public record FairnessSummaryResponse(
            long totalMatchingRuns,
            long totalEligibleEvaluations,
            Map<String, Long> topRankedByBloodGroup,
            Map<String, Long> topRankedByRegion,
            long topRankedPediatricCount,
            long topRankedAdultCount,
            String note
    ) {}
}
