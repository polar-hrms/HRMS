package com.polar.hrms.report.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReportScheduleResponse(
        UUID scheduleId,
        String reportCode,
        String format,
        String frequency,
        List<String> recipients,
        Instant nextRunAt,
        Instant lastRunAt,
        String lastStatus,
        boolean active,
        Instant createdAt) {
}
