package org.pranagrid.allocation.donor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.pranagrid.allocation.recipient.BloodGroup;
import org.pranagrid.allocation.recipient.OrganType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "donor_organs")
public class DonorOrgan {

    @Id
    private UUID id;

    @Column(name = "donor_code", nullable = false, unique = true, length = 64)
    private String donorCode;

    @Column(name = "retrieval_hospital_id", nullable = false)
    private UUID retrievalHospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "organ_type", nullable = false, length = 32)
    private OrganType organType;

    @Column(name = "blood_group", nullable = false, length = 8)
    private BloodGroup bloodGroup;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "hla_alleles", nullable = false, columnDefinition = "jsonb")
    private List<String> hlaAlleles;

    @Column(name = "retrieved_at", nullable = false)
    private Instant retrievedAt;

    @Column(name = "cold_ischemia_deadline")
    private Instant coldIschemiaDeadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DonorOrganStatus status;

    @Column(name = "synthetic_data", nullable = false)
    private boolean syntheticData;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DonorOrgan() {}

    public DonorOrgan(UUID id, String donorCode, UUID retrievalHospitalId, OrganType organType,
                      BloodGroup bloodGroup, List<String> hlaAlleles, Instant retrievedAt,
                      Instant coldIschemiaDeadline, boolean syntheticData, String notes, Instant now) {
        this.id = id;
        this.donorCode = donorCode;
        this.retrievalHospitalId = retrievalHospitalId;
        this.organType = organType;
        this.bloodGroup = bloodGroup;
        this.hlaAlleles = hlaAlleles;
        this.retrievedAt = retrievedAt;
        this.coldIschemiaDeadline = coldIschemiaDeadline;
        this.status = DonorOrganStatus.AVAILABLE;
        this.syntheticData = syntheticData;
        this.notes = notes;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void setStatus(DonorOrganStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getDonorCode() { return donorCode; }
    public UUID getRetrievalHospitalId() { return retrievalHospitalId; }
    public OrganType getOrganType() { return organType; }
    public BloodGroup getBloodGroup() { return bloodGroup; }
    public List<String> getHlaAlleles() { return hlaAlleles; }
    public Instant getRetrievedAt() { return retrievedAt; }
    public Instant getColdIschemiaDeadline() { return coldIschemiaDeadline; }
    public DonorOrganStatus getStatus() { return status; }
    public boolean isSyntheticData() { return syntheticData; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
