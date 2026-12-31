package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LeaveEncashmentResponse(
        UUID encashmentRequestId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        int balanceYear,
        BigDecimal daysRequested,
        BigDecimal encashmentValue,
        String status,
        Instant requestedAt,
        UUID approvedBy,
        Instant approvedAt,
        String reviewRemarks) {
}
