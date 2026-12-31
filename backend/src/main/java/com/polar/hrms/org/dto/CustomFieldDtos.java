package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CustomFieldDtos {

    private CustomFieldDtos() {
    }

    public record CustomFieldRequest(
            @NotBlank @Size(max = 60) String fieldKey,
            @NotBlank @Size(max = 150) String label,
            @NotBlank @Size(max = 20) String fieldType,
            List<String> options,
            @Size(max = 100) String sectionName,
            Boolean required,
            Integer sortOrder,
            Boolean active) {
    }

    public record CustomFieldResponse(
            UUID customFieldId,
            String fieldKey,
            String label,
            String fieldType,
            List<String> options,
            String sectionName,
            boolean required,
            int sortOrder,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }
}
