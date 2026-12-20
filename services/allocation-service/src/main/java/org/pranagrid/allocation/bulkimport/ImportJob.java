package org.pranagrid.allocation.bulkimport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "import_jobs")
public class ImportJob {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "import_type", nullable = false, length = 32)
    private ImportType importType;

    @Column(nullable = false, length = 255)
    private String filename;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ImportStatus status;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "succeeded_rows", nullable = false)
    private int succeededRows;

    @Column(name = "failed_rows", nullable = false)
    private int failedRows;

    @Column(name = "duplicate_rows", nullable = false)
    private int duplicateRows;

    @Column(name = "uploaded_by", nullable = false)
    private UUID uploadedBy;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ImportJob() {}

    public ImportJob(UUID id, ImportType importType, String filename, ImportStatus status,
                     int totalRows, int succeededRows, int failedRows, int duplicateRows,
                     UUID uploadedBy, Instant startedAt, Instant completedAt) {
        this.id = id;
        this.importType = importType;
        this.filename = filename;
        this.status = status;
        this.totalRows = totalRows;
        this.succeededRows = succeededRows;
        this.failedRows = failedRows;
        this.duplicateRows = duplicateRows;
        this.uploadedBy = uploadedBy;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
    }

    public UUID getId() { return id; }
    public ImportType getImportType() { return importType; }
    public String getFilename() { return filename; }
    public ImportStatus getStatus() { return status; }
    public int getTotalRows() { return totalRows; }
    public int getSucceededRows() { return succeededRows; }
    public int getFailedRows() { return failedRows; }
    public int getDuplicateRows() { return duplicateRows; }
    public UUID getUploadedBy() { return uploadedBy; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
