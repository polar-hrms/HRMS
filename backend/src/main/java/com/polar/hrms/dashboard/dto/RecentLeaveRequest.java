package com.polar.hrms.dashboard.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record RecentLeaveRequest(
        UUID leaveRequestId,
        String leaveTypeCode,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal totalDays,
        String status,
        Instant appliedAt) {
}
