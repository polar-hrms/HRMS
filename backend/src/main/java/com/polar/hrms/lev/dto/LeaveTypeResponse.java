package com.polar.hrms.lev.dto;

import java.time.Instant;
import java.util.UUID;

public record LeaveTypeResponse(
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        boolean paid,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
