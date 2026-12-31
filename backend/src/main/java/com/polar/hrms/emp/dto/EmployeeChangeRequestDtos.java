package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * GAP-M4-05: employee profile change-request DTOs.
 */
public final class EmployeeChangeRequestDtos {

    private EmployeeChangeRequestDtos() {
    }

    public record ChangeRequestCreate(
            @NotBlank @Size(max = 60) String fieldName,
            @NotBlank @Size(max = 1000) String newValue,
            @Size(max = 1000) String reason,
            UUID supportingDocumentId) {
    }

    public record ChangeRequestDecision(
            @Size(max = 1000) String remarks) {
    }

    public record ChangeRequestResponse(
            UUID changeRequestId,
            UUID employeeId,
            String employeeCode,
            String employeeName,
            UUID requestedBy,
            String fieldName,
            String oldValue,
            String newValue,
            String reason,
            UUID supportingDocumentId,
            String status,
            UUID reviewedBy,
            Instant reviewedAt,
            String reviewRemarks,
            Instant createdAt,
            Instant updatedAt) {
    }
}
