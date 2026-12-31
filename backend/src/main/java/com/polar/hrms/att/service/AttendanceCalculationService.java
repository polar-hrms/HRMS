package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.AttendanceSummaryResponse;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import com.polar.hrms.shift.service.EmployeeShiftLookup;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Shared Phase 6 attendance calculations.
 *
 * <p>Attendance date derivation (D-33): an overnight shift belongs to the
 * calendar date on which it starts. A check-in during the early-morning tail of
 * yesterday's overnight shift is therefore recorded against yesterday. Shift
 * times are wall-clock values in the organization-profile timezone.</p>
 */
@Component
public class AttendanceCalculationService {

    private final AttendancePolicyRepository policyRepository;
    private final AttendanceHolidayResolver holidayResolver;
    private final OrganizationProfileRepository organizationProfileRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final EmployeeShiftLookup shiftLookup;

    public AttendanceCalculationService(
            AttendancePolicyRepository policyRepository,
            AttendanceHolidayResolver holidayResolver,
            OrganizationProfileRepository organizationProfileRepository,
            ShiftAssignmentRepository assignmentRepository,
            ShiftRepository shiftRepository,
            ShiftWorkingDayRepository workingDayRepository,
            EmployeeShiftLookup shiftLookup) {
        this.policyRepository = policyRepository;
        this.holidayResolver = holidayResolver;
        this.organizationProfileRepository = organizationProfileRepository;
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.workingDayRepository = workingDayRepository;
        this.shiftLookup = shiftLookup;
    }

    public AttendancePolicy requirePolicy(UUID tenantId) {
        return policyRepository.findActiveByTenantId(tenantId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "ATTENDANCE_POLICY_MISSING",
                        "No attendance policy is configured for this tenant"));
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

    public Instant toInstant(LocalDate date, LocalTime time, ZoneId zone) {
        return LocalDateTime.of(date, time).atZone(zone).toInstant();
    }

    /**
     * D-33 derivation. The previous-day overnight tail wins so a 00:30 check-in
     * belongs to the shift that started yesterday, not to a shift starting
     * later today. Otherwise the current tenant date is used.
     */
    public LocalDate deriveAttendanceDate(UUID tenantId, Employee employee, Instant now) {
        ZoneId zone = tenantZone(tenantId);
        ZonedDateTime localNow = now.atZone(zone);
        LocalDate today = localNow.toLocalDate();
        LocalTime localTime = localNow.toLocalTime();
        LocalDate yesterday = today.minusDays(1);

        Shift previousShift = shiftLookup
                .shiftOn(employee.getEmployeeId(), yesterday)
                .orElse(null);
        if (shiftLookup.isActiveOvernightTail(previousShift, localTime)) {
            return yesterday;
        }
        if (previousShift == null) {
            AttendancePolicy policy = requirePolicy(tenantId);
            boolean policyOvernight = !policy.getStandardEndTime()
                    .isAfter(policy.getStandardStartTime());
            if (policyOvernight && localTime.isBefore(policy.getStandardEndTime())) {
                return yesterday;
            }
        }
        return today;
    }

    public ExpectedWindow expectedWindow(
            UUID tenantId, Employee employee, LocalDate attendanceDate) {
        ZoneId zone = tenantZone(tenantId);
        ShiftAssignment assignment = assignmentRepository
                .findCurrent(employee.getEmployeeId(), attendanceDate)
                .orElse(null);
        if (assignment != null) {
            Shift shift = shiftRepository.findById(assignment.getShiftId()).orElse(null);
            if (shift != null) {
                return window(
                        zone,
                        attendanceDate,
                        shift.getShiftId(),
                        shift.getShiftCode(),
                        shift.getShiftName(),
                        shift.getStartTime(),
                        shift.getEndTime(),
                        shift.getGracePeriodMinutes(),
                        shift.getBreakDurationMinutes());
            }
        }
        AttendancePolicy policy = requirePolicy(tenantId);
        return window(
                zone,
                attendanceDate,
                null,
                null,
                null,
                policy.getStandardStartTime(),
                policy.getStandardEndTime(),
                policy.getGracePeriodMinutes(),
                0);
    }

    private ExpectedWindow window(
            ZoneId zone,
            LocalDate attendanceDate,
            UUID shiftId,
            String shiftCode,
            String shiftName,
            LocalTime startTime,
            LocalTime endTime,
            int graceMinutes,
            int breakMinutes) {
        boolean overnight = !endTime.isAfter(startTime);
        Instant expectedStart = toInstant(attendanceDate, startTime, zone);
        Instant expectedEnd = toInstant(
                overnight ? attendanceDate.plusDays(1) : attendanceDate, endTime, zone);
        return new ExpectedWindow(
                shiftId,
                shiftCode,
                shiftName,
                startTime,
                endTime,
                overnight,
                expectedStart,
                expectedEnd,
                graceMinutes,
                breakMinutes);
    }

    public int lateMinutes(Instant checkInAt, ExpectedWindow window) {
        Instant threshold = window.expectedStartAt().plusSeconds(window.graceMinutes() * 60L);
        return (int) Math.max(0, Duration.between(threshold, checkInAt).toMinutes());
    }

    public int earlyDepartureMinutes(Instant checkOutAt, ExpectedWindow window) {
        AttendancePolicy policy = null;
        return earlyDepartureMinutes(checkOutAt, window, 0);
    }

    public int earlyDepartureMinutes(
            Instant checkOutAt, ExpectedWindow window, int earlyGraceMinutes) {
        Instant threshold = checkOutAt.plusSeconds(earlyGraceMinutes * 60L);
        return (int) Math.max(0, Duration.between(threshold, window.expectedEndAt()).toMinutes());
    }

    public int workedMinutes(Instant checkInAt, Instant checkOutAt, int breakMinutes) {
        if (checkInAt == null || checkOutAt == null) {
            return 0;
        }
        long minutes = Duration.between(checkInAt, checkOutAt).toMinutes() - breakMinutes;
        return (int) Math.max(0, minutes);
    }

    public String presenceStatus(boolean workFromHome) {
        return workFromHome
                ? AttendanceRecord.STATUS_WORK_FROM_HOME
                : AttendanceRecord.STATUS_PRESENT;
    }

    /**
     * A completed check-in/check-out pair is PRESENT (or WORK_FROM_HOME) at or
     * above the policy full-day threshold and HALF_DAY below it. ABSENT is a
     * deliberate HR status for a day with no presence, so a tiny presence is
     * never silently rewritten to ABSENT.
     */
    public String completedPresenceStatus(
            boolean workFromHome, int workedMinutes, AttendancePolicy policy) {
        if (workedMinutes >= policy.getFullDayMinimumMinutes()) {
            return workFromHome
                    ? AttendanceRecord.STATUS_WORK_FROM_HOME
                    : AttendanceRecord.STATUS_PRESENT;
        }
        return AttendanceRecord.STATUS_HALF_DAY;
    }

    /**
     * Monthly summary. Calendar holidays and weekly offs are derived from the
     * policy, shift pattern, and holiday calendar up to today; explicit records
     * are counted separately so manually recorded statuses are never lost.
     */
    public AttendanceSummaryResponse summarize(
            UUID tenantId,
            Employee employee,
            LocalDate from,
            LocalDate to,
            List<AttendanceRecord> records) {
        AttendanceValidation.validateRange(from, to);
        AttendancePolicy policy = requirePolicy(tenantId);
        LocalDate today = tenantToday(tenantId);
        LocalDate effectiveTo = to.isAfter(today) ? today : to;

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
                                        Collectors.toSet())));

        Set<LocalDate> calendarHolidays = new HashSet<>(holidayResolver
                .resolvedHolidaysForEmployee(employee.getEmployeeId(),
                        employee.getWorkLocationId(), from, effectiveTo));

        Map<LocalDate, AttendanceRecord> byDate = records.stream()
                .filter(record -> !record.getAttendanceDate().isAfter(today))
                .collect(Collectors.toMap(
                        AttendanceRecord::getAttendanceDate,
                        Function.identity(),
                        (first, second) -> first));

        Set<LocalDate> holidayDays = new HashSet<>(calendarHolidays);
        Set<LocalDate> weeklyOffDays = new HashSet<>();
        int expectedWorkingDays = 0;
        int notMarkedDays = 0;

        for (LocalDate date = from; !date.isAfter(effectiveTo); date = date.plusDays(1)) {
            boolean holiday = calendarHolidays.contains(date);
            boolean working = !holiday && isWorkingDay(
                    date, employee, assignments, shifts, workingDays, policy);
            if (working) {
                expectedWorkingDays++;
            } else if (!holiday) {
                weeklyOffDays.add(date);
            }
            AttendanceRecord record = byDate.get(date);
            if (working && (record == null
                    || AttendanceRecord.STATUS_NOT_MARKED.equals(record.getAttendanceStatus()))) {
                notMarkedDays++;
            }
        }

        int presentDays = 0;
        int workFromHomeDays = 0;
        int halfDays = 0;
        int absentDays = 0;
        int onLeaveDays = 0;
        // PA-11: approved future leave is reported separately so counted
        // parts never exceed the total that stops at today.
        int upcomingLeaveDays = (int) records.stream()
                .filter(record -> record.getAttendanceDate().isAfter(today))
                .filter(record -> !record.getAttendanceDate().isAfter(to))
                .filter(record -> AttendanceRecord.STATUS_ON_LEAVE.equals(
                        record.getAttendanceStatus()))
                .map(AttendanceRecord::getAttendanceDate)
                .distinct()
                .count();
        long totalWorkedMinutes = 0;
        int lateCount = 0;
        int earlyDepartureCount = 0;

        for (AttendanceRecord record : byDate.values()) {
            switch (record.getAttendanceStatus()) {
                case AttendanceRecord.STATUS_PRESENT -> presentDays++;
                case AttendanceRecord.STATUS_WORK_FROM_HOME -> workFromHomeDays++;
                case AttendanceRecord.STATUS_HALF_DAY -> halfDays++;
                case AttendanceRecord.STATUS_ABSENT -> absentDays++;
                case AttendanceRecord.STATUS_ON_LEAVE -> onLeaveDays++;
                case AttendanceRecord.STATUS_HOLIDAY -> holidayDays.add(record.getAttendanceDate());
                case AttendanceRecord.STATUS_WEEKLY_OFF -> {
                    if (!calendarHolidays.contains(record.getAttendanceDate())) {
                        weeklyOffDays.add(record.getAttendanceDate());
                    }
                }
                default -> {
                    // NOT_MARKED is already represented in notMarkedDays.
                }
            }
            totalWorkedMinutes += record.getWorkedMinutes() == null
                    ? 0 : record.getWorkedMinutes();
            if (record.getLateMinutes() > 0) {
                lateCount++;
            }
            if (record.getEarlyDepartureMinutes() > 0) {
                earlyDepartureCount++;
            }
        }

        return new AttendanceSummaryResponse(
                employee.getEmployeeId(),
                employee.getEmployeeCode(),
                employeeName(employee),
                from,
                to,
                // Only days up to today are classified above, so the calendar
                // total must stop at the same boundary. Reporting the full
                // requested span made 31 days look like 13 accounted days.
                (int) ChronoUnit.DAYS.between(from, effectiveTo) + 1,
                expectedWorkingDays,
                presentDays,
                workFromHomeDays,
                halfDays,
                absentDays,
                weeklyOffDays.size(),
                holidayDays.size(),
                onLeaveDays,
                upcomingLeaveDays,
                notMarkedDays,
                totalWorkedMinutes,
                lateCount,
                earlyDepartureCount);
    }

    /**
     * Counts expected working days for one employee in an inclusive range
     * using the employee's shift working days, the attendance-policy weekly
     * offs (fallback), and location-scoped holidays (PA-06).
     */
    public int expectedWorkingDays(
            Employee employee,
            LocalDate from,
            LocalDate to,
            AttendancePolicy policy) {
        if (from.isAfter(to)) {
            return 0;
        }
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
                                        Collectors.toSet())));
        Set<LocalDate> holidays = holidayResolver
                .resolvedHolidays(employee.getWorkLocationId(), from, to);
        int expected = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (holidays.contains(date)) {
                continue;
            }
            if (isWorkingDay(date, employee, assignments, shifts, workingDays, policy)) {
                expected++;
            }
        }
        return expected;
    }

    private boolean isWorkingDay(
            LocalDate date,
            Employee employee,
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
        return !policy.getWeeklyOffDays().contains(date.getDayOfWeek().getValue());
    }

    public String employeeName(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getMiddleName() != null && !employee.getMiddleName().isBlank()) {
            name.append(' ').append(employee.getMiddleName());
        }
        name.append(' ').append(employee.getLastName());
        return name.toString().trim();
    }

    public record ExpectedWindow(
            UUID shiftId,
            String shiftCode,
            String shiftName,
            LocalTime startTime,
            LocalTime endTime,
            boolean overnight,
            Instant expectedStartAt,
            Instant expectedEndAt,
            int graceMinutes,
            int breakMinutes) {
    }
}
