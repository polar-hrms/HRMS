package com.polar.hrms.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaveBalanceSummary(
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        BigDecimal balanceDays,
        BigDecimal usedDays,
        BigDecimal annualEntitlementDays) {
}
