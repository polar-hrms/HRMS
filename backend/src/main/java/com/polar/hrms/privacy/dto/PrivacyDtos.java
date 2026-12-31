package com.polar.hrms.privacy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PrivacyDtos {

    private PrivacyDtos() {
    }

    public record PrivacyNoticeResponse(
            UUID noticeId,
            String version,
            String title,
            String content,
            String purposeSummary,
            Instant effectiveFrom,
            Instant publishedAt,
            boolean tenantSpecific,
            boolean current,
            boolean accepted,
            boolean optionalSensitiveWithdrawn) {
    }

    public record PrivacyConsentRecordResponse(
            UUID consentId,
            UUID noticeId,
            String noticeVersion,
            String purpose,
            String action,
            Instant recordedAt,
            String ipAddress,
            String userAgent) {
    }

    public record PublishPrivacyNoticeRequest(
            @NotBlank(message = "Version is required")
            @Size(max = 40, message = "Version must be at most 40 characters")
            String version,
            @NotBlank(message = "Title is required")
            @Size(max = 200, message = "Title must be at most 200 characters")
            String title,
            @NotBlank(message = "Content is required")
            String content,
            @NotBlank(message = "Purpose summary is required")
            String purposeSummary,
            Instant effectiveFrom) {
    }

    public record WithdrawConsentRequest(
            @NotBlank(message = "Purpose is required")
            @Size(max = 64, message = "Purpose must be at most 64 characters")
            String purpose) {
    }

    public record PrivacyNoticeCatalogResponse(
            String platformDefaultVersion,
            String effectiveVersion,
            boolean tenantOverride,
            java.util.List<PrivacyNoticeResponse> notices) {
    }
}
