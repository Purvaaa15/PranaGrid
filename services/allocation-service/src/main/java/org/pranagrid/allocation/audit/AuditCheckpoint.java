package org.pranagrid.allocation.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_checkpoints")
public class AuditCheckpoint {

    @Id
    private UUID id;

    @Column(name = "from_seq_no", nullable = false)
    private long fromSeqNo;

    @Column(name = "to_seq_no", nullable = false)
    private long toSeqNo;

    @Column(name = "tip_hash", nullable = false, length = 64)
    private String tipHash;

    @Column(name = "record_count", nullable = false)
    private long recordCount;

    @Column(name = "key_id", nullable = false, length = 80)
    private String keyId;

    @Column(name = "algorithm", nullable = false, length = 32)
    private String algorithm;

    @Column(name = "signature_base64", nullable = false, columnDefinition = "TEXT")
    private String signatureBase64;

    @Column(name = "public_key_base64", nullable = false, columnDefinition = "TEXT")
    private String publicKeyBase64;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AuditCheckpoint() {}

    public AuditCheckpoint(UUID id, long fromSeqNo, long toSeqNo, String tipHash, long recordCount,
                           String keyId, String algorithm, String signatureBase64, String publicKeyBase64,
                           UUID createdBy, Instant createdAt) {
        this.id = id;
        this.fromSeqNo = fromSeqNo;
        this.toSeqNo = toSeqNo;
        this.tipHash = tipHash;
        this.recordCount = recordCount;
        this.keyId = keyId;
        this.algorithm = algorithm;
        this.signatureBase64 = signatureBase64;
        this.publicKeyBase64 = publicKeyBase64;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public long getFromSeqNo() { return fromSeqNo; }
    public long getToSeqNo() { return toSeqNo; }
    public String getTipHash() { return tipHash; }
    public long getRecordCount() { return recordCount; }
    public String getKeyId() { return keyId; }
    public String getAlgorithm() { return algorithm; }
    public String getSignatureBase64() { return signatureBase64; }
    public String getPublicKeyBase64() { return publicKeyBase64; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
