package com.polar.hrms.privacy.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PersonalDataExportDtos {

    private PersonalDataExportDtos() {
    }

    public record PersonalDataExportResponse(
            UUID requestId,
            UUID employeeId,
            UUID requestedBy,
            boolean requestedForSelf,
            String format,
            String status,
            Instant generatedAt,
            Instant expiresAt,
            Instant downloadedAt,
            int downloadCount,
            boolean expired,
            int rowCap,
            int byteSize,
            String downloadUrl,
            Map<String, Integer> sectionCounts) {
    }

    public record PersonalDataExportDownload(
            String fileName,
            String contentType,
            byte[] content) {
    }

    public record PersonalDataExportListResponse(
            List<PersonalDataExportResponse> exports) {
    }
}
