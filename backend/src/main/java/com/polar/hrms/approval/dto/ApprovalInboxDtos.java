package com.polar.hrms.approval.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ApprovalInboxDtos {

    private ApprovalInboxDtos() {
    }

    public record ApprovalInboxItem(
            String type,
            UUID recordId,
            UUID employeeId,
            String employeeCode,
            String employeeName,
            String title,
            String summary,
            LocalDate fromDate,
            LocalDate toDate,
            String status,
            Instant submittedAt,
            String deepLink) {
    }

    public record ApprovalCounts(
            long leave,
            long regularization,
            long overtime,
            long shiftSwap,
            long total) {
    }

    public record ApprovalInboxResponse(
            List<ApprovalInboxItem> items,
            long total,
            int page,
            int size,
            int totalPages,
            ApprovalCounts counts) {
    }
}
