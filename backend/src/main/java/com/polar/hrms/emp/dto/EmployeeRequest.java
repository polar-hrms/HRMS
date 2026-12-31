package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

public record EmployeeRequest(
        @Size(max = 40) String employeeCode,
        @NotBlank @Size(max = 100) String firstName,
        @Size(max = 100) String middleName,
        @NotBlank @Size(max = 100) String lastName,
        @Past LocalDate dateOfBirth,
        @Pattern(regexp = "^$|MALE|FEMALE|OTHER", message = "Gender must be MALE, FEMALE or OTHER")
        String gender,
        UUID genderId,
        UUID maritalStatusId,
        @Email @Size(max = 255) String personalEmail,
        @NotBlank @Email @Size(max = 255) String officialEmail,
        @Size(max = 30) String contactNumber,
        @NotNull LocalDate dateOfJoining,
        UUID departmentId,
        UUID designationId,
        UUID reportingManagerId,
        UUID employmentTypeId,
        UUID workLocationId,
        @Size(max = 200) String qualification,
        @DecimalMin(value = "0.0", message = "Work experience cannot be negative")
        @Digits(integer = 3, fraction = 1, message = "Work experience supports at most one decimal place")
        BigDecimal workExperienceYears,
        @Size(max = 500) String profilePhotoUrl,
        UUID employeeCategoryId,
        Map<String, String> customFields
) {
    public EmployeeRequest(
            String employeeCode,
            String firstName,
            String middleName,
            String lastName,
            LocalDate dateOfBirth,
            String gender,
            UUID genderId,
            UUID maritalStatusId,
            String personalEmail,
            String officialEmail,
            String contactNumber,
            LocalDate dateOfJoining,
            UUID departmentId,
            UUID designationId,
            UUID reportingManagerId,
            UUID employmentTypeId,
            UUID workLocationId,
            String qualification,
            BigDecimal workExperienceYears,
            String profilePhotoUrl,
            UUID employeeCategoryId) {
        this(employeeCode, firstName, middleName, lastName, dateOfBirth, gender,
                genderId, maritalStatusId, personalEmail, officialEmail, contactNumber,
                dateOfJoining, departmentId, designationId, reportingManagerId,
                employmentTypeId, workLocationId, qualification, workExperienceYears,
                profilePhotoUrl, employeeCategoryId, null);
    }
}
