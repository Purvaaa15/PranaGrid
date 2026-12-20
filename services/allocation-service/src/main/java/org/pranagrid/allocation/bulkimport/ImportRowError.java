package org.pranagrid.allocation.bulkimport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "import_row_errors")
public class ImportRowError {

    @Id
    private UUID id;

    @Column(name = "import_job_id", nullable = false)
    private UUID importJobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "error_code", nullable = false, length = 48)
    private String errorCode;

    @Column(name = "error_message", nullable = false, columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "raw_row", nullable = false, columnDefinition = "TEXT")
    private String rawRow;

    protected ImportRowError() {}

    public ImportRowError(UUID id, UUID importJobId, int rowNumber, String errorCode, String errorMessage, String rawRow) {
        this.id = id;
        this.importJobId = importJobId;
        this.rowNumber = rowNumber;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.rawRow = rawRow;
    }

    public UUID getId() { return id; }
    public UUID getImportJobId() { return importJobId; }
    public int getRowNumber() { return rowNumber; }
    public String getErrorCode() { return errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public String getRawRow() { return rawRow; }
}
