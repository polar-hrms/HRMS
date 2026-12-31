package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EmployeeImportJobResponse(
        UUID importJobId,
        String fileName,
        String fileFormat,
        String mode,
        String status,
        int totalRows,
        int validRows,
        int invalidRows,
        int importedRows,
        String errorMessage,
        Instant startedAt,
        Instant completedAt,
        List<RowError> errors) {

    public record RowError(int rowNumber, String column, String message) {
    }
}
