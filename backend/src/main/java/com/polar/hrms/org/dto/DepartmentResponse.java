package com.polar.hrms.org.dto;

import java.time.Instant;
import java.util.UUID;

public record DepartmentResponse(
        UUID departmentId,
        String departmentCode,
        String departmentName,
        UUID parentDepartmentId,
        String parentDepartmentName,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
