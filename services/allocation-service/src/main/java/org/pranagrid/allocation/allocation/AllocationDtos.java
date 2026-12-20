package org.pranagrid.allocation.allocation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class AllocationDtos {

    private AllocationDtos() {}

    public record ProposeAllocationRequest(
            @NotNull UUID matchingRunId,
            @NotNull UUID waitlistEntryId
    ) {}

    public record DecisionRequest(
            @NotBlank @Size(min = 5, max = 1000) String rationale
    ) {}

    public record AllocationResponse(
            UUID id,
            String caseId,
            UUID donorOrganId,
            UUID recipientId,
            UUID waitlistEntryId,
            UUID receivingHospitalId,
            UUID matchingRunId,
            String policyCode,
            int policyVersion,
            AllocationStatus status,
            UUID proposedBy,
            Instant proposedAt,
            UUID decidedBy,
            Instant decidedAt,
            String decisionRationale,
            Map<String, Object> explanationJson
    ) {
        public static AllocationResponse from(Allocation a) {
            return new AllocationResponse(
                    a.getId(), a.getCaseId(), a.getDonorOrganId(), a.getRecipientId(),
                    a.getWaitlistEntryId(), a.getReceivingHospitalId(), a.getMatchingRunId(),
                    a.getPolicyCode(), a.getPolicyVersion(), a.getStatus(),
                    a.getProposedBy(), a.getProposedAt(), a.getDecidedBy(), a.getDecidedAt(),
                    a.getDecisionRationale(), a.getExplanationJson()
            );
        }
    }
}
