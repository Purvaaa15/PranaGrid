package org.pranagrid.allocation.recipient;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "recipients")
public class Recipient {

    @Id
    private UUID id;

    @Column(name = "synthetic_mrn", nullable = false, unique = true, length = 64)
    private String syntheticMrn;

    @Column(name = "hospital_id", nullable = false)
    private UUID hospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "organ_needed", nullable = false, length = 32)
    private OrganType organNeeded;

    @Column(name = "blood_group", nullable = false, length = 8)
    private BloodGroup bloodGroup;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "hla_alleles", nullable = false, columnDefinition = "jsonb")
    private List<String> hlaAlleles;

    @Column(name = "age_years", nullable = false)
    private int ageYears;

    @Column(name = "pediatric_priority", nullable = false)
    private boolean pediatricPriority;

    @Column(name = "clinical_urgency", nullable = false)
    private int clinicalUrgency;

    @Column(name = "medically_eligible", nullable = false)
    private boolean medicallyEligible;

    @Column(name = "eligibility_notes", columnDefinition = "TEXT")
    private String eligibilityNotes;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Recipient() {}

    public Recipient(UUID id, String syntheticMrn, UUID hospitalId, OrganType organNeeded,
                     BloodGroup bloodGroup, List<String> hlaAlleles, int ageYears,
                     boolean pediatricPriority, int clinicalUrgency, boolean medicallyEligible,
                     String eligibilityNotes, Instant now) {
        this.id = id;
        this.syntheticMrn = syntheticMrn;
        this.hospitalId = hospitalId;
        this.organNeeded = organNeeded;
        this.bloodGroup = bloodGroup;
        this.hlaAlleles = hlaAlleles;
        this.ageYears = ageYears;
        this.pediatricPriority = pediatricPriority;
        this.clinicalUrgency = clinicalUrgency;
        this.medicallyEligible = medicallyEligible;
        this.eligibilityNotes = eligibilityNotes;
        this.registeredAt = now;
        this.updatedAt = now;
    }

    public void updateEligibility(int clinicalUrgency, boolean medicallyEligible, String notes, Instant now) {
        this.clinicalUrgency = clinicalUrgency;
        this.medicallyEligible = medicallyEligible;
        this.eligibilityNotes = notes;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getSyntheticMrn() { return syntheticMrn; }
    public UUID getHospitalId() { return hospitalId; }
    public OrganType getOrganNeeded() { return organNeeded; }
    public BloodGroup getBloodGroup() { return bloodGroup; }
    public List<String> getHlaAlleles() { return hlaAlleles; }
    public int getAgeYears() { return ageYears; }
    public boolean isPediatricPriority() { return pediatricPriority; }
    public int getClinicalUrgency() { return clinicalUrgency; }
    public boolean isMedicallyEligible() { return medicallyEligible; }
    public String getEligibilityNotes() { return eligibilityNotes; }
    public Instant getRegisteredAt() { return registeredAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
