package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.util.UUID;

public record EmployeeDocumentFileResponse(
        UUID fileId,
        String fileName,
        String contentType,
        long sizeBytes,
        String sha256,
        Instant uploadedAt,
        String downloadUrl
) {
}
