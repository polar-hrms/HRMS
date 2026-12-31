package com.polar.hrms.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ReportScheduleRequest(
        @NotBlank String reportCode,
        String format,
        @NotBlank String frequency,
        @NotEmpty List<String> recipients,
        Map<String, Object> filters,
        Instant nextRunAt) {
}
