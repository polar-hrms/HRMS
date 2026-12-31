package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record DepartmentRequest(
        @NotBlank @Size(max = 40) String departmentCode,
        @NotBlank @Size(max = 150) String departmentName,
        UUID parentDepartmentId,
        String description
) {
}
