package org.pranagrid.allocation.matching;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "matching_runs")
public class MatchingRun {

    @Id
    private UUID id;

    @Column(name = "donor_organ_id", nullable = false)
    private UUID donorOrganId;

    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Column(name = "policy_code", nullable = false, length = 64)
    private String policyCode;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion;

    @Column(name = "input_snapshot_hash", nullable = false, length = 64)
    private String inputSnapshotHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_snapshot_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> inputSnapshotJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> resultJson;

    @Column(name = "candidate_count", nullable = false)
    private int candidateCount;

    @Column(name = "eligible_count", nullable = false)
    private int eligibleCount;

    @Column(name = "executed_by", nullable = false)
    private UUID executedBy;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    protected MatchingRun() {}

    public MatchingRun(UUID id, UUID donorOrganId, UUID policyId, String policyCode, int policyVersion,
                       String inputSnapshotHash, Map<String, Object> inputSnapshotJson,
                       Map<String, Object> resultJson, int candidateCount, int eligibleCount,
                       UUID executedBy, Instant executedAt) {
        this.id = id;
        this.donorOrganId = donorOrganId;
        this.policyId = policyId;
        this.policyCode = policyCode;
        this.policyVersion = policyVersion;
        this.inputSnapshotHash = inputSnapshotHash;
        this.inputSnapshotJson = inputSnapshotJson;
        this.resultJson = resultJson;
        this.candidateCount = candidateCount;
        this.eligibleCount = eligibleCount;
        this.executedBy = executedBy;
        this.executedAt = executedAt;
    }

    public UUID getId() { return id; }
    public UUID getDonorOrganId() { return donorOrganId; }
    public UUID getPolicyId() { return policyId; }
    public String getPolicyCode() { return policyCode; }
    public int getPolicyVersion() { return policyVersion; }
    public String getInputSnapshotHash() { return inputSnapshotHash; }
    public Map<String, Object> getInputSnapshotJson() { return inputSnapshotJson; }
    public Map<String, Object> getResultJson() { return resultJson; }
    public int getCandidateCount() { return candidateCount; }
    public int getEligibleCount() { return eligibleCount; }
    public UUID getExecutedBy() { return executedBy; }
    public Instant getExecutedAt() { return executedAt; }
}
