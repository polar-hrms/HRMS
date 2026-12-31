package com.polar.hrms.att.dto;

import java.time.Instant;
import java.util.UUID;

public record AttendancePeriodLockResponse(
        UUID periodLockId,
        int year,
        int month,
        boolean locked,
        Instant lockedAt,
        UUID lockedBy,
        Instant reopenedAt,
        UUID reopenedBy,
        Instant createdAt) {
}
