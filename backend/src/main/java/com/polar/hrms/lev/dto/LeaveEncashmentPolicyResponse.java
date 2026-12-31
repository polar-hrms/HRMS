package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LeaveEncashmentPolicyResponse(
        UUID encashmentPolicyId,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        BigDecimal maxEncashmentPercent,
        int eligibilityMonths,
        String encashmentRate,
        BigDecimal customRateAmount,
        String financialYearApplicability,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
