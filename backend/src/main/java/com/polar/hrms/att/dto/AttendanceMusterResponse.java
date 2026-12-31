package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * GAP-M5-02: monthly muster roll grid (employee x date) with per-day status,
 * marks and period lock state, plus per-employee totals.
 */
public record AttendanceMusterResponse(
        LocalDate from,
        LocalDate to,
        List<LocalDate> dates,
        boolean periodLocked,
        List<MusterEmployeeRow> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public record MusterDay(
            LocalDate date,
            String status,
            boolean locked,
            boolean marked,
            Instant checkInAt,
            Instant checkOutAt,
            Integer workedMinutes,
            int lateMinutes,
            int earlyDepartureMinutes) {
    }

    public record MusterTotals(
            int totalDays,
            int expectedWorkingDays,
            int presentDays,
            int workFromHomeDays,
            int halfDays,
            int absentDays,
            int onLeaveDays,
            int holidayDays,
            int weeklyOffDays,
            int notMarkedDays,
            int lateCount,
            long totalWorkedMinutes) {
    }

    public record MusterEmployeeRow(
            UUID employeeId,
            String employeeCode,
            String employeeName,
            UUID departmentId,
            String departmentName,
            UUID workLocationId,
            String workLocationName,
            List<MusterDay> days,
            MusterTotals totals) {
    }
}
