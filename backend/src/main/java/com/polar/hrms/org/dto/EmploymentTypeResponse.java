package com.polar.hrms.org.dto;

import java.time.Instant;
import java.util.UUID;

public record EmploymentTypeResponse(
        UUID employmentTypeId,
        String employmentTypeCode,
        String employmentTypeName,
        String description,
        int probationPeriodMonths,
        boolean autoConfirmEnabled,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
