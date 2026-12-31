package com.polar.hrms.dashboard.dto;

import java.util.UUID;

/** Department headcount for the tenant administration dashboard. */
public record DepartmentOverview(
        UUID departmentId,
        String departmentName,
        long employeeCount) {
}
