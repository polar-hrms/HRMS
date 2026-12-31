package com.polar.hrms.att.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record OvertimeEntryResponse(
        UUID overtimeEntryId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate attendanceDate,
        int otMinutes,
        String otType,
        BigDecimal multiplier,
        String approvalStatus,
        UUID approvedBy,
        Instant approvedAt,
        String rejectionReason,
        Instant calculatedAt) {
}
