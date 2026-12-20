package org.pranagrid.allocation.donor;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.pranagrid.allocation.recipient.BloodGroup;
import org.pranagrid.allocation.recipient.OrganType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DonorOrganDtos {

    private DonorOrganDtos() {}

    public record CreateDonorOrganRequest(
            @NotBlank @Size(max = 64) String donorCode,
            @NotNull UUID retrievalHospitalId,
            @NotNull OrganType organType,
            @NotNull BloodGroup bloodGroup,
            List<String> hlaAlleles,
            @NotNull Instant retrievedAt,
            Instant coldIschemiaDeadline,
            Boolean syntheticData,
            String notes
    ) {}

    public record DonorOrganResponse(
            UUID id,
            String donorCode,
            UUID retrievalHospitalId,
            OrganType organType,
            BloodGroup bloodGroup,
            List<String> hlaAlleles,
            Instant retrievedAt,
            Instant coldIschemiaDeadline,
            DonorOrganStatus status,
            boolean syntheticData,
            String notes,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static DonorOrganResponse from(DonorOrgan d) {
            return new DonorOrganResponse(
                    d.getId(), d.getDonorCode(), d.getRetrievalHospitalId(), d.getOrganType(),
                    d.getBloodGroup(), d.getHlaAlleles(), d.getRetrievedAt(), d.getColdIschemiaDeadline(),
                    d.getStatus(), d.isSyntheticData(), d.getNotes(), d.getCreatedAt(), d.getUpdatedAt()
            );
        }
    }
}
