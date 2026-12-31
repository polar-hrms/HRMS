package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class LabourCodeDtos {

    private LabourCodeDtos() {
    }

    public record MasterRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String description,
            Boolean defaultCategory,
            Boolean active) {
    }

    public record EmployeeCategoryResponse(
            UUID employeeCategoryId,
            String categoryCode,
            String categoryName,
            String description,
            boolean isDefault,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record EstablishmentTypeResponse(
            UUID establishmentTypeId,
            String typeCode,
            String typeName,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }
}
