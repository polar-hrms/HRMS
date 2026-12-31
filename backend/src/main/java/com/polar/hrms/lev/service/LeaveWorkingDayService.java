package com.polar.hrms.lev.service;

import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.common.holiday.HolidayProvider;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves the working dates a leave request actually covers. Holidays are
 * consumed exclusively through {@link HolidayProvider}; the leave module never
 * queries the attendance holiday table directly.
 */
@Component
public class LeaveWorkingDayService {

    private final OrganizationProfileRepository organizationProfileRepository;
    private final AttendancePolicyRepository attendancePolicyRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final HolidayProvider holidayProvider;

    public LeaveWorkingDayService(
            OrganizationProfileRepository organizationProfileRepository,
            AttendancePolicyRepository attendancePolicyRepository,
            ShiftAssignmentRepository assignmentRepository,
            ShiftRepository shiftRepository,
            ShiftWorkingDayRepository workingDayRepository,
            HolidayProvider holidayProvider) {
        this.organizationProfileRepository = organizationProfileRepository;
        this.attendancePolicyRepository = attendancePolicyRepository;
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.workingDayRepository = workingDayRepository;
        this.holidayProvider = holidayProvider;
    }

    public ZoneId tenantZone(UUID tenantId) {
        return organizationProfileRepository.findActiveByTenantId(tenantId)
                .map(profile -> profile.getTimezone())
                .filter(timezone -> timezone != null && !timezone.isBlank())
                .map(timezone -> {
                    try {
                        return ZoneId.of(timezone);
                    } catch (DateTimeException exception) {
                        return ZoneId.systemDefault();
                    }
                })
                .orElseGet(ZoneId::systemDefault);
    }

    public LocalDate tenantToday(UUID tenantId) {
        return LocalDate.now(tenantZone(tenantId));
    }

    public Set<LocalDate> holidays(
            UUID tenantId, Employee employee, LocalDate from, LocalDate to) {
        return holidayProvider.holidaysForEmployee(
                tenantId, employee.getEmployeeId(), employee.getWorkLocationId(), from, to);
    }

    public List<LocalDate> workingDates(
            UUID tenantId, Employee employee, LocalDate from, LocalDate to) {
        Set<LocalDate> holidays = holidays(tenantId, employee, from, to);
        List<ShiftAssignment> assignments =
                assignmentRepository.findHistory(employee.getEmployeeId());
        Set<UUID> shiftIds = assignments.stream()
                .map(ShiftAssignment::getShiftId)
                .collect(Collectors.toSet());
        Map<UUID, Shift> shifts = shiftIds.isEmpty()
                ? Map.of()
                : shiftRepository.findAllById(shiftIds).stream()
                        .collect(Collectors.toMap(Shift::getShiftId, Function.identity()));
        Map<UUID, Set<Integer>> workingDays = shiftIds.isEmpty()
                ? Map.of()
                : workingDayRepository.findByShiftIds(shiftIds).stream()
                        .collect(Collectors.groupingBy(
                                ShiftWorkingDay::getShiftId,
                                Collectors.mapping(
                                        day -> (int) day.getDayOfWeek(),
                                        Collectors.toCollection(HashSet::new))));
        AttendancePolicy policy = attendancePolicyRepository
                .findActiveByTenantId(tenantId)
                .orElse(null);

        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (holidays.contains(date)) {
                continue;
            }
            if (isWorkingDay(date, assignments, shifts, workingDays, policy)) {
                dates.add(date);
            }
        }
        return dates;
    }

    /**
     * Dates consumed by a leave request. When the policy enables the sandwich
     * rule, off-days and holidays between the first and last working date are
     * included so a Friday-Monday leave also counts the weekend.
     */
    public List<LocalDate> leaveDates(
            UUID tenantId,
            Employee employee,
            LocalDate from,
            LocalDate to,
            boolean sandwichRuleEnabled) {
        List<LocalDate> working = workingDates(tenantId, employee, from, to);
        if (!sandwichRuleEnabled || working.size() < 2) {
            return working;
        }
        LocalDate first = working.get(0);
        LocalDate last = working.get(working.size() - 1);
        List<LocalDate> expanded = new ArrayList<>();
        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            expanded.add(date);
        }
        return expanded;
    }

    private boolean isWorkingDay(
            LocalDate date,
            List<ShiftAssignment> assignments,
            Map<UUID, Shift> shifts,
            Map<UUID, Set<Integer>> workingDays,
            AttendancePolicy policy) {
        ShiftAssignment assignment = assignments.stream()
                .filter(candidate -> !candidate.getEffectiveFrom().isAfter(date))
                .filter(candidate -> candidate.getEffectiveTo() == null
                        || !candidate.getEffectiveTo().isBefore(date))
                .findFirst()
                .orElse(null);
        if (assignment != null) {
            Shift shift = shifts.get(assignment.getShiftId());
            if (shift != null) {
                Set<Integer> days = workingDays.getOrDefault(shift.getShiftId(), Set.of());
                return days.contains(date.getDayOfWeek().getValue());
            }
        }
        if (policy != null) {
            List<Integer> weeklyOff = policy.getWeeklyOffDays();
            return !weeklyOff.contains(date.getDayOfWeek().getValue());
        }
        int day = date.getDayOfWeek().getValue();
        return day <= 5;
    }

    /**
     * Convenience for tests and diagnostics: describes the tenant's holiday
     * count without exposing attendance entities to the leave API.
     */
    public Map<LocalDate, Boolean> holidayCalendar(
            UUID tenantId, Employee employee, LocalDate from, LocalDate to) {
        Set<LocalDate> holidays = holidays(tenantId, employee, from, to);
        Map<LocalDate, Boolean> result = new HashMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            result.put(date, holidays.contains(date));
        }
        return result;
    }
}
