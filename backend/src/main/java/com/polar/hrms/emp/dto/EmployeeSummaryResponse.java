package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * List/team representation. Deliberately excludes date_of_birth,
 * personal_email, contact_number, and emergency contacts.
 */
public record EmployeeSummaryResponse(
        UUID employeeId,
        String employeeCode,
        String firstName,
        String middleName,
        String lastName,
        String officialEmail,
        LocalDate dateOfJoining,
        UUID departmentId,
        String departmentName,
        UUID designationId,
        String designationName,
        UUID workLocationId,
        String workLocationName,
        UUID branchId,
        String branchName,
        UUID reportingManagerId,
        String reportingManagerName,
        String employmentStatus,
        String profilePhotoUrl,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        UUID employeeCategoryId,
        String employeeCategoryCode,
        String employeeCategoryName
) {
}
