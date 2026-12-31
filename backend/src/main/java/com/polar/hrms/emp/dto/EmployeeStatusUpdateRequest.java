package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record EmployeeStatusUpdateRequest(
        @NotBlank
        @Pattern(
                regexp = "ACTIVE|INACTIVE|ON_NOTICE|TERMINATED",
                message = "Employment status must be ACTIVE, INACTIVE, ON_NOTICE or TERMINATED")
        String employmentStatus
) {
}
