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
@Table(name = "matching_policies")
public class MatchingPolicy {

    @Id
    private UUID id;

    @Column(name = "policy_code", nullable = false, length = 64)
    private String policyCode;

    @Column(nullable = false)
    private int version;

    @Column(name = "organ_type", nullable = false, length = 32)
    private String organType;

    @Column(name = "clinical_validation_status", nullable = false, length = 64)
    private String clinicalValidationStatus;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String disclaimer;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rules_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> rulesJson;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MatchingPolicy() {}

    public MatchingPolicy(UUID id, String policyCode, int version, String organType,
                          String clinicalValidationStatus, String disclaimer,
                          Map<String, Object> rulesJson, boolean active, UUID createdBy, Instant createdAt) {
        this.id = id;
        this.policyCode = policyCode;
        this.version = version;
        this.organType = organType;
        this.clinicalValidationStatus = clinicalValidationStatus;
        this.disclaimer = disclaimer;
        this.rulesJson = rulesJson;
        this.active = active;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getPolicyCode() { return policyCode; }
    public int getVersion() { return version; }
    public String getOrganType() { return organType; }
    public String getClinicalValidationStatus() { return clinicalValidationStatus; }
    public String getDisclaimer() { return disclaimer; }
    public Map<String, Object> getRulesJson() { return rulesJson; }
    public boolean isActive() { return active; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
