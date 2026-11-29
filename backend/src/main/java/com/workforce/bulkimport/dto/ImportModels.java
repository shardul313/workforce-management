package com.workforce.bulkimport.dto;

import com.workforce.common.enums.ImportStatus;
import java.time.Instant;

public final class ImportModels {
    private ImportModels() {}

    public record Job(Long id, String originalFilename, ImportStatus status, int totalRows, int processedRows,
            int successfulRows, int failedRows, String errorMessage, Instant createdAt, Instant startedAt, Instant completedAt) {}

    public record RowError(int rowNumber, String code, String reason) {}
}