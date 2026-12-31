package com.polar.hrms.org.dto;

import java.time.Instant;
import java.util.UUID;

public record DesignationResponse(
        UUID designationId,
        String designationCode,
        String designationName,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
