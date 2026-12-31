package com.polar.hrms.scheduler.service;

import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.service.AttendanceHolidayResolver;
import com.polar.hrms.att.repository.AttendancePeriodLockRepository;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Marks overdue unmarked working days ABSENT. Only days strictly older than
 * the tenant's auto_absent_window_hours are eligible, and locked periods,
 * weekly offs, holidays and approved leave are skipped (D-57).
 */
@Component
public class AutoAbsentJob implements TenantJob {

    private static final int MAX_LOOKBACK_DAYS = 90;
    private static final UUID SYSTEM_ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final EmployeeRepository employeeRepository;
    private final AttendancePolicyRepository policyRepository;
    private final AttendanceRecordRepository recordRepository;
    private final AttendanceHolidayResolver holidayResolver;
    private final AttendancePeriodLockRepository periodLockRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final AttendanceCalculationService calculation;
    private final AuditService auditService;

    public AutoAbsentJob(
            EmployeeRepository employeeRepository,
            AttendancePolicyRepository policyRepository,
            AttendanceRecordRepository recordRepository,
            AttendanceHolidayResolver holidayResolver,
            AttendancePeriodLockRepository periodLockRepository,
            LeaveRequestRepository leaveRequestRepository,
            ShiftAssignmentRepository assignmentRepository,
            ShiftWorkingDayRepository workingDayRepository,
            AttendanceCalculationService calculation,
            AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.policyRepository = policyRepository;
        this.recordRepository = recordRepository;
        this.holidayResolver = holidayResolver;
        this.periodLockRepository = periodLockRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.assignmentRepository = assignmentRepository;
        this.workingDayRepository = workingDayRepository;
        this.calculation = calculation;
        this.auditService = auditService;
    }

    @Override
    public String name() {
        return JobRun.AUTO_ABSENT_MARKER;
    }

    @Override
    public int execute(UUID tenantId) {
        LocalDate today = calculation.tenantToday(tenantId);
        AttendancePolicy policy = calculation.requirePolicy(tenantId);
        int windowDays = Math.max(1, policy.getAutoAbsentWindowHours() / 24);
        LocalDate cutoffExclusive = today.minusDays(windowDays);
        LocalDate earliest = today.minusDays(MAX_LOOKBACK_DAYS);

        Map<UUID, Set<Integer>> shiftWorkingDays = new HashMap<>();
        Map<String, Boolean> lockCache = new HashMap<>();
        int processed = 0;

        for (Employee employee : employeeRepository.findActiveEmployees()) {
            LocalDate start = employee.getDateOfJoining().isAfter(earliest)
                    ? employee.getDateOfJoining()
                    : earliest;
            for (LocalDate date = start; date.isBefore(cutoffExclusive); date = date.plusDays(1)) {
                if (periodLocked(periodLockRepository, lockCache, date)) {
                    continue;
                }
                if (recordRepository.findActiveByEmployeeAndDate(
                        employee.getEmployeeId(), date).isPresent()) {
                    continue;
                }
                if (holidayResolver.isHolidayForEmployee(
                        employee.getEmployeeId(), date, employee.getWorkLocationId())) {
                    continue;
                }
                if (!isWorkingDay(
                        employee, date, policy, shiftWorkingDays)) {
                    continue;
                }
                if (leaveRequestRepository.existsApprovedCovering(
                        employee.getEmployeeId(), date)) {
                    continue;
                }

                AttendanceRecord record = new AttendanceRecord(
                        tenantId, employee.getEmployeeId(), date, SYSTEM_ACTOR);
                record.applyValues(
                        AttendanceRecord.STATUS_ABSENT,
                        null,
                        null,
                        null,
                        null,
                        null,
                        0,
                        0,
                        "Marked absent by the auto-absent scheduled job",
                        SYSTEM_ACTOR);
                recordRepository.save(record);
                processed++;
            }
        }
        recordRepository.flush();

        auditService.recordSystem(tenantId, "PERIOD_ABSENT_JOB_RUN", "JOB_RUN", null,
                Map.of("jobName", name(), "processedCount", processed));
        return processed;
    }

    private boolean periodLocked(
            AttendancePeriodLockRepository repository,
            Map<String, Boolean> cache,
            LocalDate date) {
        String key = date.getYear() + "-" + date.getMonthValue();
        return cache.computeIfAbsent(key, ignored -> repository.existsActiveLock(
                date.getYear(), date.getMonthValue()));
    }

    private boolean isWorkingDay(
            Employee employee,
            LocalDate date,
            AttendancePolicy policy,
            Map<UUID, Set<Integer>> shiftWorkingDays) {
        Optional<ShiftAssignment> assignment = assignmentRepository
                .findCurrent(employee.getEmployeeId(), date);
        if (assignment.isPresent()) {
            Set<Integer> days = shiftWorkingDays.computeIfAbsent(
                    assignment.get().getShiftId(),
                    shiftId -> {
                        List<ShiftWorkingDay> rows = workingDayRepository
                                .findByShiftIds(List.of(shiftId));
                        Set<Integer> result = new HashSet<>();
                        for (ShiftWorkingDay row : rows) {
                            result.add((int) row.getDayOfWeek());
                        }
                        return result;
                    });
            return days.contains(date.getDayOfWeek().getValue());
        }
        return !policy.getWeeklyOffDays().contains(date.getDayOfWeek().getValue());
    }
}
