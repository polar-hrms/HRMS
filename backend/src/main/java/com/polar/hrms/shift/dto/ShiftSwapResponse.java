package com.polar.hrms.shift.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ShiftSwapResponse(
        UUID swapRequestId,
        UUID requesterId,
        String requesterCode,
        String requesterName,
        UUID targetEmployeeId,
        String targetCode,
        String targetName,
        UUID requesterAssignmentId,
        UUID targetAssignmentId,
        LocalDate swapDate,
        String reason,
        String status,
        Instant requestedAt,
        UUID reviewedBy,
        Instant reviewedAt,
        String reviewRemarks,
        String consentStatus,
        UUID consentRecordedBy,
        Instant consentRecordedAt,
        String consentRemarks) {
}
