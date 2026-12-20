package org.pranagrid.allocation.waitlist;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.pranagrid.allocation.recipient.OrganType;

import java.time.Instant;
import java.util.UUID;

public final class WaitlistDtos {

    private WaitlistDtos() {}

    public record AddToWaitlistRequest(
            @NotNull UUID recipientId,
            @Min(1) @Max(5) Integer urgencyLevel,
            Instant listedAt,
            String reason
    ) {}

    public record UpdateWaitlistRequest(
            @Min(1) @Max(5) int urgencyLevel,
            @NotNull WaitlistStatus status,
            String reason
    ) {}

    public record WaitlistResponse(
            UUID id,
            UUID recipientId,
            UUID hospitalId,
            OrganType organType,
            int urgencyLevel,
            WaitlistStatus status,
            Instant listedAt,
            Instant updatedAt,
            String statusReason
    ) {
        public static WaitlistResponse from(WaitlistEntry w) {
            return new WaitlistResponse(
                    w.getId(), w.getRecipientId(), w.getHospitalId(), w.getOrganType(),
                    w.getUrgencyLevel(), w.getStatus(), w.getListedAt(), w.getUpdatedAt(), w.getStatusReason()
            );
        }
    }
}
