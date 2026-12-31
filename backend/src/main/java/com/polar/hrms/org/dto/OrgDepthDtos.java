package com.polar.hrms.org.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Phase 12 organization-depth payloads. Grouping the small records keeps the
 * request/response shapes of the six related resources in one place; they are
 * still plain records with the same validation rules as the Phase 4 DTOs.
 */
public final class OrgDepthDtos {

    private OrgDepthDtos() {
    }

    public record DivisionRequest(
            @NotBlank @Size(max = 40) String divisionCode,
            @NotBlank @Size(max = 150) String divisionName,
            UUID headEmployeeId,
            @Size(max = 2000) String description
    ) {
    }

    public record DivisionResponse(
            UUID divisionId,
            String divisionCode,
            String divisionName,
            UUID headEmployeeId,
            String headEmployeeName,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record TeamRequest(
            @NotBlank @Size(max = 40) String teamCode,
            @NotBlank @Size(max = 150) String teamName,
            UUID parentTeamId,
            UUID divisionId,
            UUID departmentId,
            UUID leadEmployeeId,
            @Size(max = 2000) String description
    ) {
    }

    public record TeamResponse(
            UUID teamId,
            String teamCode,
            String teamName,
            UUID parentTeamId,
            String parentTeamName,
            UUID divisionId,
            String divisionName,
            UUID departmentId,
            String departmentName,
            UUID leadEmployeeId,
            String leadEmployeeName,
            long memberCount,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record TeamMemberRequest(
            @NotNull UUID employeeId,
            @NotBlank @Size(max = 20) String role,
            LocalDate effectiveFrom,
            LocalDate effectiveTo
    ) {
    }

    public record TeamMemberResponse(
            UUID teamMemberId,
            UUID teamId,
            UUID employeeId,
            String employeeCode,
            String employeeName,
            String role,
            LocalDate effectiveFrom,
            LocalDate effectiveTo
    ) {
    }

    public record JobGradeRequest(
            @NotBlank @Size(max = 40) String gradeCode,
            @NotBlank @Size(max = 120) String gradeName,
            @NotNull @Min(1) @Max(20) Integer level,
            @DecimalMin("0.0") BigDecimal salaryBandMin,
            @DecimalMin("0.0") BigDecimal salaryBandMax,
            UUID currencyId,
            @Size(max = 2000) String description
    ) {
    }

    public record JobGradeResponse(
            UUID jobGradeId,
            String gradeCode,
            String gradeName,
            int level,
            BigDecimal salaryBandMin,
            BigDecimal salaryBandMax,
            UUID currencyId,
            String currencyCode,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record CostCenterRequest(
            @NotBlank @Size(max = 40) String costCenterCode,
            @NotBlank @Size(max = 150) String costCenterName,
            UUID parentCostCenterId,
            UUID managerEmployeeId,
            @Size(max = 2000) String description
    ) {
    }

    public record CostCenterResponse(
            UUID costCenterId,
            String costCenterCode,
            String costCenterName,
            UUID parentCostCenterId,
            String parentCostCenterName,
            UUID managerEmployeeId,
            String managerEmployeeName,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record PositionRequest(
            @NotBlank @Size(max = 40) String positionCode,
            @NotBlank @Size(max = 150) String positionTitle,
            UUID jobGradeId,
            UUID departmentId,
            UUID workLocationId,
            UUID designationId,
            @NotNull @DecimalMin("0.01") @DecimalMax("10.00") BigDecimal fteBudget,
            @NotBlank @Size(max = 20) String status,
            @Size(max = 2000) String description
    ) {
    }

    public record PositionIncumbentRequest(
            UUID employeeId
    ) {
    }

    public record PositionResponse(
            UUID positionId,
            String positionCode,
            String positionTitle,
            UUID jobGradeId,
            String gradeCode,
            UUID departmentId,
            String departmentName,
            UUID workLocationId,
            String workLocationName,
            UUID designationId,
            String designationName,
            BigDecimal fteBudget,
            String status,
            UUID incumbentEmployeeId,
            String incumbentEmployeeName,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record OrgChartNode(
            UUID employeeId,
            String employeeCode,
            String fullName,
            String designationName,
            String departmentName,
            UUID reportingManagerId,
            String employmentStatus,
            int level,
            long childCount,
            List<OrgChartNode> children
    ) {
    }
}
