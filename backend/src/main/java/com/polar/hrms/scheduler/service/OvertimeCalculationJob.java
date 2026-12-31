package com.polar.hrms.scheduler.service;

import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.entity.OvertimeEntry;
import com.polar.hrms.att.entity.OvertimePolicy;
import com.polar.hrms.att.service.AttendanceHolidayResolver;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.repository.OvertimeEntryRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.att.service.OvertimeService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveLedgerRepository;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.service.LeaveBalanceService;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Daily overtime calculation and compensatory-off accrual.
 *
 * <p>Reads yesterday's completed attendance, classifies the day as WEEKDAY,
 * WEEKEND or HOLIDAY, and writes an idempotent PENDING overtime entry bounded by
 * the policy's daily, weekly and monthly caps. When the attendance policy has
 * comp-off enabled and the employee worked a holiday/weekly off, one COMP_OFF
 * day is credited through the leave ledger.</p>
 */
@Component
public class OvertimeCalculationJob implements TenantJob {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final AttendanceRecordRepository attendanceRepository;
    private final AttendancePolicyRepository attendancePolicyRepository;
    private final AttendanceHolidayResolver holidayResolver;
    private final OvertimeEntryRepository overtimeEntryRepository;
    private final OvertimeService overtimeService;
    private final EmployeeRepository employeeRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveLedgerRepository leaveLedgerRepository;
    private final LeaveBalanceService balanceService;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final AttendanceCalculationService calculation;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public OvertimeCalculationJob(
            AttendanceRecordRepository attendanceRepository,
            AttendancePolicyRepository attendancePolicyRepository,
            AttendanceHolidayResolver holidayResolver,
            OvertimeEntryRepository overtimeEntryRepository,
            OvertimeService overtimeService,
            EmployeeRepository employeeRepository,
            LeaveTypeRepository leaveTypeRepository,
            LeavePolicyRepository leavePolicyRepository,
            LeaveLedgerRepository leaveLedgerRepository,
            LeaveBalanceService balanceService,
            ShiftWorkingDayRepository workingDayRepository,
            AttendanceCalculationService calculation,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.attendanceRepository = attendanceRepository;
        this.attendancePolicyRepository = attendancePolicyRepository;
        this.holidayResolver = holidayResolver;
        this.overtimeEntryRepository = overtimeEntryRepository;
        this.overtimeService = overtimeService;
        this.employeeRepository = employeeRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.leavePolicyRepository = leavePolicyRepository;
        this.leaveLedgerRepository = leaveLedgerRepository;
        this.balanceService = balanceService;
        this.workingDayRepository = workingDayRepository;
        this.calculation = calculation;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    @Override
    public String name() {
        return JobRun.OVERTIME_CALCULATION;
    }

    @Override
    public int execute(UUID tenantId) {
        LocalDate date = calculation.tenantToday(tenantId).minusDays(1);
        OvertimePolicy overtimePolicy =
                overtimeService.ensureDefault(tenantId, SYSTEM_ACTOR);
        AttendancePolicy attendancePolicy = attendancePolicyRepository
                .findActiveByTenantId(tenantId).orElse(null);
        List<AttendanceRecord> records = attendanceRepository.findForDate(date);
        int processed = 0;

        for (AttendanceRecord record : records) {
            if (record.getCheckInAt() == null
                    || record.getCheckOutAt() == null
                    || record.getWorkedMinutes() == null
                    || record.getExpectedStartAt() == null
                    || record.getExpectedEndAt() == null) {
                continue;
            }
            Employee employee = employeeRepository.findActiveById(record.getEmployeeId())
                    .orElse(null);
            if (employee == null) {
                continue;
            }
            if (overtimePolicy.getEligibilityEmploymentTypeIds() != null
                    && !overtimePolicy.getEligibilityEmploymentTypeIds().isEmpty()
                    && !overtimePolicy.getEligibilityEmploymentTypeIds()
                            .contains(employee.getEmploymentTypeId())) {
                continue;
            }
            boolean holiday = holidayResolver.isHolidayForEmployee(
                    employee.getEmployeeId(), date, employee.getWorkLocationId());
            boolean weeklyOff = isWeeklyOff(record, attendancePolicy, date);
            String type = holiday
                    ? OvertimeEntry.TYPE_HOLIDAY
                    : weeklyOff ? OvertimeEntry.TYPE_WEEKEND
                    : OvertimeEntry.TYPE_WEEKDAY;

            int expectedMinutes = (int) Duration.between(
                    record.getExpectedStartAt(), record.getExpectedEndAt()).toMinutes()
                    - record.getBreakMinutes();
            int rawOt = record.getWorkedMinutes() - Math.max(expectedMinutes, 0);
            int otMinutes = capOvertime(
                    employee, date, rawOt, overtimePolicy);
            if (otMinutes >= overtimePolicy.getMinimumOtMinutes()
                    && !overtimeEntryRepository.existsForEmployeeAndDate(
                            employee.getEmployeeId(), date)) {
                OvertimeEntry saved = overtimeEntryRepository.saveAndFlush(new OvertimeEntry(
                        tenantId,
                        employee.getEmployeeId(),
                        record.getAttendanceId(),
                        date,
                        overtimePolicy.getOvertimePolicyId(),
                        otMinutes,
                        type,
                        overtimePolicy.multiplierFor(type),
                        overtimePolicy.isApprovalRequired(),
                        SYSTEM_ACTOR));
                String employeeName = employeeName(employee);
                Map<String, String> placeholders = Map.of(
                        "employeeName", employeeName,
                        "date", date.toString(),
                        "otMinutes", String.valueOf(saved.getOtMinutes()));
                if (overtimePolicy.isApprovalRequired()) {
                    workflowNotifier.notifyManagersAndHr(
                            tenantId,
                            employee.getEmployeeId(),
                            "OVERTIME_APPROVAL_PENDING",
                            "OVERTIME_ENTRY",
                            saved.getOvertimeEntryId(),
                            "/attendance/overtime",
                            placeholders);
                } else {
                    workflowNotifier.notifyEmployee(
                            tenantId,
                            employee.getEmployeeId(),
                            "OVERTIME_APPROVED",
                            "OVERTIME_ENTRY",
                            saved.getOvertimeEntryId(),
                            "/attendance/overtime",
                            placeholders);
                }
                processed++;
            }

            if (attendancePolicy != null
                    && attendancePolicy.isCompOffEnabled()
                    && (holiday || weeklyOff)
                    && record.getWorkedMinutes()
                            >= attendancePolicy.getCompOffMinWorkedMinutes()) {
                processed += grantCompOff(
                        tenantId, employee, date, attendancePolicy);
            }
        }

        auditService.recordSystem(tenantId, "OVERTIME_CALCULATION_JOB_RUN", "JOB_RUN",
                null, Map.of("jobName", name(), "processedCount", processed));
        return processed;
    }

    private String employeeName(Employee employee) {
        if (employee == null) {
            return "";
        }
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        return (first + " " + last).trim();
    }

    private int capOvertime(
            Employee employee, LocalDate date, int rawOt, OvertimePolicy policy) {
        if (rawOt <= 0) {
            return 0;
        }
        int capped = Math.min(rawOt, policy.getDailyCapMinutes());
        LocalDate weekStart = date.minusDays(6);
        long weekly = overtimeEntryRepository.sumMinutesBetween(
                employee.getEmployeeId(), weekStart, date);
        capped = (int) Math.min(capped,
                Math.max(policy.getWeeklyCapMinutes() - weekly, 0));
        LocalDate monthStart = date.withDayOfMonth(1);
        long monthly = overtimeEntryRepository.sumMinutesBetween(
                employee.getEmployeeId(), monthStart, date);
        capped = (int) Math.min(capped,
                Math.max(policy.getMonthlyCapMinutes() - monthly, 0));
        return Math.max(capped, 0);
    }

    private boolean isWeeklyOff(
            AttendanceRecord record,
            AttendancePolicy policy,
            LocalDate date) {
        if (record.getShiftId() != null) {
            return !workingDayRepository.existsByShiftIdAndDayOfWeekAndIsDeletedFalse(
                    record.getShiftId(), date.getDayOfWeek().getValue());
        }
        return policy != null
                && policy.getWeeklyOffDays().contains(date.getDayOfWeek().getValue());
    }

    private int grantCompOff(
            UUID tenantId,
            Employee employee,
            LocalDate date,
            AttendancePolicy attendancePolicy) {
        LeaveType type = leaveTypeRepository.findActiveByCode("COMPENSATORY")
                .orElse(null);
        if (type == null) {
            return 0;
        }
        if (leaveLedgerRepository.existsEntryOnDate(
                employee.getEmployeeId(),
                type.getLeaveTypeId(),
                com.polar.hrms.lev.entity.LeaveLedger.ENTRY_ACCRUAL,
                date)) {
            return 0;
        }
        LeavePolicy policy = leavePolicyRepository
                .findApplicable(type.getLeaveTypeId(), employee.getWorkLocationId(),
                        employee.getEmployeeCategoryId(), null, null, date)
                .stream()
                .findFirst()
                .orElse(null);
        if (policy == null) {
            return 0;
        }
        LocalDate expiry = attendancePolicy.getCompOffExpiryDays() > 0
                ? date.plus(attendancePolicy.getCompOffExpiryDays(), ChronoUnit.DAYS)
                : null;
        return balanceService.creditCompOff(
                tenantId,
                employee,
                policy,
                date.getYear(),
                BigDecimal.ONE,
                date,
                expiry,
                SYSTEM_ACTOR);
    }
}
