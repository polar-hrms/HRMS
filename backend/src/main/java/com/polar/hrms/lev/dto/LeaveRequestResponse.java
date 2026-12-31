package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeaveRequestResponse(
        UUID leaveRequestId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        boolean paid,
        LocalDate startDate,
        LocalDate endDate,
        boolean halfDay,
        String halfDaySide,
        BigDecimal totalDays,
        String status,
        String reason,
        Instant appliedAt,
        UUID reviewedBy,
        Instant reviewedAt,
        String reviewRemarks,
        Instant cancelledAt,
        UUID cancelledBy,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        Integer currentStageOrder,
        String currentStageName,
        String currentApproverName,
        boolean canReview,
        Integer workflowVersion) {
}
