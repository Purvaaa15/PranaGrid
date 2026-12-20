package org.pranagrid.allocation.allocation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "allocations")
public class Allocation {

    @Id
    private UUID id;

    @Column(name = "case_id", nullable = false, unique = true, length = 64)
    private String caseId;

    @Column(name = "donor_organ_id", nullable = false)
    private UUID donorOrganId;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "waitlist_entry_id", nullable = false)
    private UUID waitlistEntryId;

    @Column(name = "receiving_hospital_id", nullable = false)
    private UUID receivingHospitalId;

    @Column(name = "matching_run_id", nullable = false)
    private UUID matchingRunId;

    @Column(name = "policy_code", nullable = false, length = 64)
    private String policyCode;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AllocationStatus status;

    @Column(name = "proposed_by", nullable = false)
    private UUID proposedBy;

    @Column(name = "proposed_at", nullable = false)
    private Instant proposedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_rationale", columnDefinition = "TEXT")
    private String decisionRationale;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "explanation_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> explanationJson;

    protected Allocation() {}

    public Allocation(UUID id, String caseId, UUID donorOrganId, UUID recipientId,
                      UUID waitlistEntryId, UUID receivingHospitalId, UUID matchingRunId,
                      String policyCode, int policyVersion, UUID proposedBy, Instant proposedAt,
                      Map<String, Object> explanationJson) {
        this.id = id;
        this.caseId = caseId;
        this.donorOrganId = donorOrganId;
        this.recipientId = recipientId;
        this.waitlistEntryId = waitlistEntryId;
        this.receivingHospitalId = receivingHospitalId;
        this.matchingRunId = matchingRunId;
        this.policyCode = policyCode;
        this.policyVersion = policyVersion;
        this.status = AllocationStatus.PENDING_APPROVAL;
        this.proposedBy = proposedBy;
        this.proposedAt = proposedAt;
        this.explanationJson = explanationJson;
    }

    public void decide(AllocationStatus decision, UUID actorId, String rationale, Instant now) {
        this.status = decision;
        this.decidedBy = actorId;
        this.decisionRationale = rationale;
        this.decidedAt = now;
    }

    public UUID getId() { return id; }
    public String getCaseId() { return caseId; }
    public UUID getDonorOrganId() { return donorOrganId; }
    public UUID getRecipientId() { return recipientId; }
    public UUID getWaitlistEntryId() { return waitlistEntryId; }
    public UUID getReceivingHospitalId() { return receivingHospitalId; }
    public UUID getMatchingRunId() { return matchingRunId; }
    public String getPolicyCode() { return policyCode; }
    public int getPolicyVersion() { return policyVersion; }
    public AllocationStatus getStatus() { return status; }
    public UUID getProposedBy() { return proposedBy; }
    public Instant getProposedAt() { return proposedAt; }
    public UUID getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecisionRationale() { return decisionRationale; }
    public Map<String, Object> getExplanationJson() { return explanationJson; }
}
