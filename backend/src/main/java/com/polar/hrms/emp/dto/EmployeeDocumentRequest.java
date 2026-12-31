package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record EmployeeDocumentRequest(
        @Size(max = 50) String documentType,
        UUID documentCategoryId,
        @NotBlank @Size(max = 200) String documentName,
        @NotBlank @Size(max = 500) String documentUrl,
        LocalDate issuedDate,
        LocalDate expiryDate
) {
}
