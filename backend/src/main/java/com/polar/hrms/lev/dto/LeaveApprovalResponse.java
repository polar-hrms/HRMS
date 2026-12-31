package com.polar.hrms.lev.dto;

import java.time.Instant;
import java.util.UUID;

public record LeaveApprovalResponse(
        UUID leaveApprovalId,
        String action,
        UUID actedBy,
        Instant actedAt,
        String remarks) {
}
