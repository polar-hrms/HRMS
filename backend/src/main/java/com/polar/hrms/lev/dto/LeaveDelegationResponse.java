package com.polar.hrms.lev.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeaveDelegationResponse(
        UUID delegationId,
        UUID delegatorEmployeeId,
        String delegatorName,
        UUID delegateEmployeeId,
        String delegateName,
        String permission,
        LocalDate startDate,
        LocalDate endDate,
        String reason,
        boolean active,
        Instant createdAt) {
}
