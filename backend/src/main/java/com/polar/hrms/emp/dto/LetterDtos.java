package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * GAP-M4-06: letter template and generated employee letter DTOs.
 */
public final class LetterDtos {

    private LetterDtos() {
    }

    public record LetterTemplateRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 30) String letterType,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank String bodyTemplate,
            Boolean active) {
    }

    public record LetterTemplateResponse(
            UUID templateId,
            String name,
            String letterType,
            String subject,
            String bodyTemplate,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record GenerateLetterRequest(
            @NotNull UUID templateId,
            @Size(max = 200) String title) {
    }

    public record LetterResponse(
            UUID letterId,
            UUID employeeId,
            UUID templateId,
            String title,
            String letterType,
            String renderedBody,
            String status,
            UUID generatedBy,
            Instant generatedAt,
            Instant sentAt,
            UUID acknowledgedBy,
            Instant acknowledgedAt,
            UUID employeeDocumentId,
            UUID fileId,
            String downloadUrl) {
    }
}
