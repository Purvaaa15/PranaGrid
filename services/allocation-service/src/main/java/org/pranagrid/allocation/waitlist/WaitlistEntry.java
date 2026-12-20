package org.pranagrid.allocation.waitlist;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.pranagrid.allocation.recipient.OrganType;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "waitlist_entries")
public class WaitlistEntry {

    @Id
    private UUID id;

    @Column(name = "recipient_id", nullable = false, unique = true)
    private UUID recipientId;

    @Column(name = "hospital_id", nullable = false)
    private UUID hospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "organ_type", nullable = false, length = 32)
    private OrganType organType;

    @Column(name = "urgency_level", nullable = false)
    private int urgencyLevel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WaitlistStatus status;

    @Column(name = "listed_at", nullable = false)
    private Instant listedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "status_reason", columnDefinition = "TEXT")
    private String statusReason;

    protected WaitlistEntry() {}

    public WaitlistEntry(UUID id, UUID recipientId, UUID hospitalId, OrganType organType,
                         int urgencyLevel, WaitlistStatus status, Instant listedAt, Instant updatedAt,
                         String statusReason) {
        this.id = id;
        this.recipientId = recipientId;
        this.hospitalId = hospitalId;
        this.organType = organType;
        this.urgencyLevel = urgencyLevel;
        this.status = status;
        this.listedAt = listedAt;
        this.updatedAt = updatedAt;
        this.statusReason = statusReason;
    }

    public void update(int urgencyLevel, WaitlistStatus status, String reason, Instant now) {
        this.urgencyLevel = urgencyLevel;
        this.status = status;
        this.statusReason = reason;
        this.updatedAt = now;
    }

    public void setStatus(WaitlistStatus status, String reason, Instant now) {
        this.status = status;
        this.statusReason = reason;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getRecipientId() { return recipientId; }
    public UUID getHospitalId() { return hospitalId; }
    public OrganType getOrganType() { return organType; }
    public int getUrgencyLevel() { return urgencyLevel; }
    public WaitlistStatus getStatus() { return status; }
    public Instant getListedAt() { return listedAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getStatusReason() { return statusReason; }
}
