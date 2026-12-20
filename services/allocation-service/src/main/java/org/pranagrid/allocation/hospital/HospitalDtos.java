package org.pranagrid.allocation.hospital;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class HospitalDtos {

    private HospitalDtos() {}

    public record CreateHospitalRequest(
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String state,
            @NotBlank @Size(max = 32) String regionCode,
            @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
            @NotBlank @Size(max = 100) String licenseNumber,
            @NotBlank @Email @Size(max = 200) String contactEmail,
            boolean transplantCapable
    ) {}

    public record HospitalResponse(
            UUID id,
            String code,
            String name,
            String city,
            String state,
            String regionCode,
            double latitude,
            double longitude,
            String licenseNumber,
            String contactEmail,
            boolean transplantCapable,
            HospitalStatus status,
            Instant verifiedAt,
            UUID verifiedBy,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static HospitalResponse from(Hospital h) {
            return new HospitalResponse(
                    h.getId(), h.getCode(), h.getName(), h.getCity(), h.getState(), h.getRegionCode(),
                    h.getLatitude(), h.getLongitude(), h.getLicenseNumber(), h.getContactEmail(),
                    h.isTransplantCapable(), h.getStatus(), h.getVerifiedAt(), h.getVerifiedBy(),
                    h.getCreatedAt(), h.getUpdatedAt()
            );
        }
    }
}
