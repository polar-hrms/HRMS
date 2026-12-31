package com.polar.hrms.emp.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Detail/self representation. Contains the personal fields that are hidden
 * from list responses. Only callers authorized by EMPLOYEE_READ,
 * EMPLOYEE_READ_SELF, or EMPLOYEE_READ_TEAM receive this shape.
 */
public record EmployeeDetailResponse(
        UUID employeeId,
        String employeeCode,
        String firstName,
        String middleName,
        String lastName,
        LocalDate dateOfBirth,
        String gender,
        UUID genderId,
        String genderCode,
        String genderName,
        UUID maritalStatusId,
        String maritalStatusCode,
        String maritalStatusName,
        String personalEmail,
        String officialEmail,
        String contactNumber,
        LocalDate dateOfJoining,
        UUID departmentId,
        String departmentName,
        UUID designationId,
        String designationName,
        UUID reportingManagerId,
        String reportingManagerName,
        UUID employmentTypeId,
        String employmentTypeName,
        UUID workLocationId,
        String workLocationName,
        UUID branchId,
        String branchName,
        String employmentStatus,
        String qualification,
        BigDecimal workExperienceYears,
        String profilePhotoUrl,
        UUID tenantUserId,
        boolean provisioned,
        LocalDate probationEndDate,
        LocalDate confirmationDate,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        UUID employeeCategoryId,
        String employeeCategoryCode,
        String employeeCategoryName,
        Map<String, String> customFields
) {
}
