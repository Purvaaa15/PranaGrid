package org.pranagrid.allocation.hospital;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "hospitals")
public class Hospital {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false, length = 100)
    private String state;

    @Column(name = "region_code", nullable = false, length = 32)
    private String regionCode;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(name = "license_number", nullable = false, unique = true, length = 100)
    private String licenseNumber;

    @Column(name = "contact_email", nullable = false, length = 200)
    private String contactEmail;

    @Column(name = "transplant_capable", nullable = false)
    private boolean transplantCapable;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private HospitalStatus status;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Hospital() {}

    public Hospital(UUID id, String code, String name, String city, String state, String regionCode,
                    double latitude, double longitude, String licenseNumber, String contactEmail,
                    boolean transplantCapable, HospitalStatus status, Instant now) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.city = city;
        this.state = state;
        this.regionCode = regionCode;
        this.latitude = latitude;
        this.longitude = longitude;
        this.licenseNumber = licenseNumber;
        this.contactEmail = contactEmail;
        this.transplantCapable = transplantCapable;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void verify(UUID adminId, Instant now) {
        this.status = HospitalStatus.VERIFIED;
        this.verifiedBy = adminId;
        this.verifiedAt = now;
        this.updatedAt = now;
    }

    public void activate(Instant now) {
        this.status = HospitalStatus.ACTIVE;
        this.updatedAt = now;
    }

    public void suspend(Instant now) {
        this.status = HospitalStatus.SUSPENDED;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCity() { return city; }
    public String getState() { return state; }
    public String getRegionCode() { return regionCode; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getLicenseNumber() { return licenseNumber; }
    public String getContactEmail() { return contactEmail; }
    public boolean isTransplantCapable() { return transplantCapable; }
    public HospitalStatus getStatus() { return status; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public UUID getVerifiedBy() { return verifiedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
