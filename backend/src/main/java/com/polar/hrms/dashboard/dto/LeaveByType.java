package com.polar.hrms.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Leave requests approved in the current tenant-local month, grouped by leave
 * type (DASH-006). Uses the same approval-month window as
 * {@code leave.approvedThisMonth}.
 */
public record LeaveByType(
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        long requests,
        BigDecimal days) {
}
