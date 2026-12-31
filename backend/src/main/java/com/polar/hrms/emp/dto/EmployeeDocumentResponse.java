package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record EmployeeDocumentResponse(
        UUID employeeDocumentId,
        UUID employeeId,
        String documentType,
        UUID documentCategoryId,
        String documentCategoryCode,
        String documentCategoryName,
        String documentName,
        String documentUrl,
        LocalDate issuedDate,
        LocalDate expiryDate,
        Instant createdAt,
        Instant updatedAt,
        EmployeeDocumentFileResponse file
) {
}
