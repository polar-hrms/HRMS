package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LeaveBalanceResponse(
        UUID leaveBalanceId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        int balanceYear,
        BigDecimal openingDays,
        BigDecimal accruedDays,
        BigDecimal usedDays,
        BigDecimal adjustedDays,
        BigDecimal carriedForwardDays,
        BigDecimal balanceDays,
        Instant updatedAt) {
}
