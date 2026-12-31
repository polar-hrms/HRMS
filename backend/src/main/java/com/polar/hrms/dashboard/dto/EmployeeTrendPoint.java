package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;

/**
 * One month of the workforce trend. {@code totalEmployees} is the number of
 * non-deleted employees who joined on or before the month end;
 * {@code activeEmployees} is the subset whose current status is ACTIVE.
 */
public record EmployeeTrendPoint(
        LocalDate month,
        long totalEmployees,
        long activeEmployees) {
}
