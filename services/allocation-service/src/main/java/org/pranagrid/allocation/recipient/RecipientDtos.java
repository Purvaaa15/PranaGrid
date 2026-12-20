package org.pranagrid.allocation.recipient;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class RecipientDtos {

    private RecipientDtos() {}

    public record CreateRecipientRequest(
            @NotBlank @Size(max = 64) String syntheticMrn,
            @NotNull UUID hospitalId,
            @NotNull OrganType organNeeded,
            @NotNull BloodGroup bloodGroup,
            List<String> hlaAlleles,
            @Min(0) @Max(120) int ageYears,
            boolean pediatricPriority,
            @Min(1) @Max(5) int clinicalUrgency,
            boolean medicallyEligible,
            String eligibilityNotes
    ) {}

    public record UpdateEligibilityRequest(
            @Min(1) @Max(5) int clinicalUrgency,
            boolean medicallyEligible,
            String eligibilityNotes
    ) {}

    public record RecipientResponse(
            UUID id,
            String syntheticMrn,
            UUID hospitalId,
            OrganType organNeeded,
            BloodGroup bloodGroup,
            List<String> hlaAlleles,
            int ageYears,
            boolean pediatricPriority,
            int clinicalUrgency,
            boolean medicallyEligible,
            String eligibilityNotes,
            Instant registeredAt,
            Instant updatedAt
    ) {
        public static RecipientResponse from(Recipient r) {
            return new RecipientResponse(
                    r.getId(), r.getSyntheticMrn(), r.getHospitalId(), r.getOrganNeeded(),
                    r.getBloodGroup(), r.getHlaAlleles(), r.getAgeYears(), r.isPediatricPriority(),
                    r.getClinicalUrgency(), r.isMedicallyEligible(), r.getEligibilityNotes(),
                    r.getRegisteredAt(), r.getUpdatedAt()
            );
        }
    }
}
