package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 12 employee 360° payloads. Encrypted values never appear in a response
 * unless the caller holds the matching read permission; the masked sibling is
 * always present.
 */
public final class EmpProfileDtos {

    private EmpProfileDtos() {
    }

    public record EducationRequest(
            @NotBlank @Size(max = 200) String degree,
            @Size(max = 200) String institution,
            @Size(max = 150) String fieldOfStudy,
            LocalDate startDate,
            LocalDate endDate,
            @Size(max = 40) String gradeOrCgpa,
            boolean highest
    ) {
    }

    public record EducationResponse(
            UUID educationId,
            UUID employeeId,
            String degree,
            String institution,
            String fieldOfStudy,
            LocalDate startDate,
            LocalDate endDate,
            String gradeOrCgpa,
            boolean highest,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record FamilyRequest(
            @NotBlank @Size(max = 30) String relation,
            @NotBlank @Size(max = 200) String fullName,
            LocalDate dateOfBirth,
            UUID genderId,
            UUID maritalStatusId,
            boolean nominee,
            boolean dependent,
            @Size(max = 30) String contactNumber,
            @Size(max = 20) String idType,
            @Size(max = 40) String idValue,
            Map<String, Integer> nominationDetails
    ) {
    }

    public record FamilyResponse(
            UUID familyMemberId,
            UUID employeeId,
            String relation,
            String fullName,
            LocalDate dateOfBirth,
            UUID genderId,
            UUID maritalStatusId,
            boolean nominee,
            boolean dependent,
            String contactNumber,
            String idType,
            String maskedIdValue,
            Map<String, Object> nominationDetails,
            String verificationStatus,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record BankAccountRequest(
            @NotBlank @Size(max = 200) String accountHolderName,
            @Size(max = 20) @Pattern(regexp = "^$|^[0-9]{6,20}$",
                    message = "Account number must be 6 to 20 digits") String accountNumber,
            @NotBlank @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$",
                    message = "IFSC must look like ABCD0123456") String ifsc,
            @NotBlank @Size(max = 150) String bankName,
            @Size(max = 150) String branch,
            @NotBlank @Size(max = 20) String accountType,
            boolean primary
    ) {
    }

    public record BankAccountResponse(
            UUID bankAccountId,
            UUID employeeId,
            String accountHolderName,
            String maskedAccountNumber,
            String accountNumber,
            String ifsc,
            String bankName,
            String branch,
            String accountType,
            boolean primary,
            boolean verified,
            Instant verifiedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record StatutoryIdRequest(
            @NotBlank @Size(max = 30) String idType,
            @NotBlank @Size(max = 40) String idValue,
            @Size(max = 20) String source
    ) {
    }

    public record StatutoryIdResponse(
            UUID statutoryIdId,
            UUID employeeId,
            String idType,
            String idValue,
            String maskedValue,
            boolean revealed,
            String verificationStatus,
            Instant verifiedAt,
            String source,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record LifecycleEventRequest(
            @NotBlank @Size(max = 30) String eventType,
            @NotNull LocalDate effectiveDate,
            Map<String, Object> oldValues,
            Map<String, Object> newValues,
            UUID approvedBy,
            UUID workflowInstanceId,
            @Size(max = 2000) String remarks
    ) {
    }

    public record LifecycleEventResponse(
            UUID lifecycleEventId,
            UUID employeeId,
            String eventType,
            LocalDate effectiveDate,
            Map<String, Object> oldValues,
            Map<String, Object> newValues,
            UUID initiatedBy,
            UUID approvedBy,
            Instant approvedAt,
            UUID workflowInstanceId,
            String remarks,
            Instant createdAt
    ) {
    }

    public record ProbationReviewRequest(
            LocalDate effectiveDate,
            @Size(max = 2000) String remarks
    ) {
    }

    public record ExitRequest(
            @NotNull LocalDate resignationDate,
            @NotNull LocalDate lastWorkingDay,
            @NotBlank @Size(max = 30) String exitType,
            Short noticePeriodDays,
            @Size(max = 4000) String exitInterviewNotes,
            List<@NotBlank @Size(max = 200) String> clearanceItems
    ) {
    }

    public record ExitResponse(
            UUID exitProcessId,
            UUID employeeId,
            LocalDate resignationDate,
            LocalDate lastWorkingDay,
            String exitType,
            Short noticePeriodDays,
            String clearanceStatus,
            String finalSettlementStatus,
            String exitInterviewNotes,
            long pendingClearanceCount,
            List<ClearanceItemResponse> clearanceItems,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record ClearanceItemRequest(
            @NotBlank @Size(max = 20) String status,
            @Size(max = 500) String remarks
    ) {
    }

    public record ClearanceItemResponse(
            UUID clearanceItemId,
            String category,
            String itemName,
            String status,
            UUID clearedBy,
            Instant clearedAt,
            String remarks
    ) {
    }

    public record EmployeeHierarchyResponse(
            UUID employeeId,
            String employeeCode,
            String fullName,
            String designationName,
            UUID reportingManagerId,
            int level,
            List<EmployeeHierarchyResponse> ancestors,
            List<EmployeeHierarchyResponse> descendants
    ) {
    }
}
