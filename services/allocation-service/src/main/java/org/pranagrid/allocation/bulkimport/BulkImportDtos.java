package org.pranagrid.allocation.bulkimport;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BulkImportDtos {

    private BulkImportDtos() {}

    public record RowErrorResponse(
            int rowNumber,
            String errorCode,
            String errorMessage,
            String rawRow
    ) {
        public static RowErrorResponse from(ImportRowError e) {
            return new RowErrorResponse(e.getRowNumber(), e.getErrorCode(), e.getErrorMessage(), e.getRawRow());
        }
    }

    public record ImportJobResponse(
            UUID id,
            ImportType importType,
            String filename,
            ImportStatus status,
            int totalRows,
            int succeededRows,
            int failedRows,
            int duplicateRows,
            UUID uploadedBy,
            Instant startedAt,
            Instant completedAt,
            List<RowErrorResponse> errors
    ) {}
}
