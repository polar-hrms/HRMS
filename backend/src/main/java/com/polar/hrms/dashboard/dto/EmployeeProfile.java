package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.UUID;

public record EmployeeProfile(
        UUID employeeId,
        String employeeCode,
        String fullName,
        String designationName,
        String departmentName,
        String workLocationName,
        String employmentStatus,
        LocalDate dateOfJoining,
        String reportingManagerName) {
}
