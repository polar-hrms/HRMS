package com.polar.hrms.shift.mapper;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.shift.dto.CurrentShiftResponse;
import com.polar.hrms.shift.dto.ShiftAssignmentResponse;
import com.polar.hrms.shift.dto.ShiftResponse;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public final class ShiftMapper {

    private static final String[] DAY_LABELS = {
            "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"
    };

    private ShiftMapper() {
    }

    public static ShiftResponse toResponse(
            Shift shift, List<Integer> workingDays, String applicableWorkLocationName) {
        return toResponse(shift, workingDays, applicableWorkLocationName, null);
    }

    public static ShiftResponse toResponse(
            Shift shift,
            List<Integer> workingDays,
            String applicableWorkLocationName,
            String applicableDepartmentName) {
        List<Integer> days = workingDays == null ? List.of() : workingDays;
        return new ShiftResponse(
                shift.getShiftId(),
                shift.getShiftCode(),
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.isOvernight(),
                shift.getBreakDurationMinutes(),
                shift.getGracePeriodMinutes(),
                days,
                workingDaysSummary(days),
                weeklyOffSummary(days),
                shift.getApplicableWorkLocationId(),
                applicableWorkLocationName,
                shift.getApplicableDepartmentId(),
                applicableDepartmentName,
                shift.getDescription(),
                shift.isActive(),
                shift.getCreatedAt(),
                shift.getUpdatedAt());
    }

    public static ShiftAssignmentResponse toResponse(
            ShiftAssignment assignment, Employee employee, Shift shift) {
        return new ShiftAssignmentResponse(
                assignment.getShiftAssignmentId(),
                assignment.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                assignment.getShiftId(),
                shift == null ? null : shift.getShiftCode(),
                shift == null ? null : shift.getShiftName(),
                shift == null ? null : shift.getStartTime(),
                shift == null ? null : shift.getEndTime(),
                shift != null && shift.isOvernight(),
                assignment.getEffectiveFrom(),
                assignment.getEffectiveTo(),
                assignment.getAssignedBy(),
                assignment.getChangeReason(),
                assignment.isActive(),
                assignment.getCreatedAt(),
                assignment.getUpdatedAt());
    }

    /**
     * Resolves the overnight end timestamp. The stored end time is a wall-clock
     * local time and is never normalized, so an overnight shift's end belongs
     * to the calendar day after {@code asOfDate}.
     */
    public static CurrentShiftResponse toCurrent(
            ShiftAssignment assignment,
            Employee employee,
            Shift shift,
            LocalDate asOfDate) {
        return toCurrent(assignment, employee, shift, asOfDate, false, null);
    }

    /**
     * WF-SHIFT-003: current-shift view for a date where an approved swap applies
     * ({@code swapApplied = true}) or a rotation supplies the shift with no plain
     * assignment ({@code assignment == null}).
     */
    public static CurrentShiftResponse toCurrent(
            ShiftAssignment assignment,
            Employee employee,
            Shift shift,
            LocalDate asOfDate,
            boolean swapApplied,
            Employee counterpart) {
        boolean overnight = shift != null && shift.isOvernight();
        LocalDateTime endsAtLocal = shift == null
                ? null
                : LocalDateTime.of(
                        overnight ? asOfDate.plusDays(1) : asOfDate,
                        shift.getEndTime());
        UUID shiftId = shift != null
                ? shift.getShiftId()
                : assignment == null ? null : assignment.getShiftId();
        return new CurrentShiftResponse(
                assignment == null ? null : assignment.getShiftAssignmentId(),
                employee == null ? null : employee.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                shiftId,
                shift == null ? null : shift.getShiftCode(),
                shift == null ? null : shift.getShiftName(),
                shift == null ? null : shift.getStartTime(),
                shift == null ? null : shift.getEndTime(),
                overnight,
                assignment == null ? null : assignment.getEffectiveFrom(),
                assignment == null ? null : assignment.getEffectiveTo(),
                assignment == null ? null : assignment.getAssignedBy(),
                assignment == null ? null : assignment.getChangeReason(),
                asOfDate,
                endsAtLocal,
                overnight,
                swapApplied,
                swapApplied && counterpart != null ? counterpart.getEmployeeId() : null,
                swapApplied ? employeeName(counterpart) : null);
    }

    public static String employeeName(Employee employee) {
        if (employee == null) {
            return null;
        }
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getMiddleName() != null && !employee.getMiddleName().isBlank()) {
            name.append(' ').append(employee.getMiddleName());
        }
        name.append(' ').append(employee.getLastName());
        return name.toString().trim();
    }

    public static String workingDaysSummary(List<Integer> workingDays) {
        if (workingDays == null || workingDays.isEmpty()) {
            return "";
        }
        return workingDays.stream()
                .filter(day -> day >= 1 && day <= 7)
                .map(day -> DAY_LABELS[day - 1])
                .collect(Collectors.joining(", "));
    }

    public static String weeklyOffSummary(List<Integer> workingDays) {
        if (workingDays == null || workingDays.isEmpty()) {
            return "";
        }
        return java.util.stream.IntStream.rangeClosed(1, 7)
                .filter(day -> !workingDays.contains(day))
                .mapToObj(day -> DAY_LABELS[day - 1])
                .collect(Collectors.joining(", "));
    }
}
