package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record EmployeeBulkUpdateRequest(
        @NotEmpty(message = "At least one employee is required")
        @Size(max = 200, message = "Bulk update supports at most 200 employees")
        List<UUID> employeeIds,

        UUID departmentId,
        UUID reportingManagerId,
        UUID workLocationId,
        UUID employeeCategoryId,
        UUID shiftId,
        LocalDate effectiveFrom,
        @Size(max = 500, message = "Change reason supports up to 500 characters")
        String changeReason) {
}
