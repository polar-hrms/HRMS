package com.polar.hrms.report.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** GAP-M9-01: stable response shape for the standard reports hub. */
public record ReportResponse(
        String code,
        String title,
        String description,
        LocalDate from,
        LocalDate to,
        List<ReportColumn> columns,
        List<Map<String, Object>> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public record ReportColumn(String key, String label, String type) {
    }

    public record ReportCatalogueItem(
            String code,
            String title,
            String description,
            String category) {
    }
}
