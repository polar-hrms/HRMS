package com.polar.hrms.scheduler.service;

import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.entity.MissingPunch;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.repository.MissingPunchRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Early-morning scan of yesterday's attendance. A record with an expected shift
 * but no check-in or no check-out becomes an AUTO_DETECTED missing punch. Leave
 * and non-working statuses are intentionally excluded.
 */
@Component
public class MissingPunchDetectionJob implements TenantJob {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private static final Set<String> EXCLUDED_STATUSES = Set.of(
            AttendanceRecord.STATUS_ON_LEAVE,
            AttendanceRecord.STATUS_HOLIDAY,
            AttendanceRecord.STATUS_WEEKLY_OFF);

    private final AttendanceRecordRepository attendanceRepository;
    private final MissingPunchRepository missingPunchRepository;
    private final AttendanceCalculationService calculation;
    private final AuditService auditService;
    private final EmployeeRepository employeeRepository;
    private final WorkflowNotifier workflowNotifier;

    public MissingPunchDetectionJob(
            AttendanceRecordRepository attendanceRepository,
            MissingPunchRepository missingPunchRepository,
            AttendanceCalculationService calculation,
            AuditService auditService,
            EmployeeRepository employeeRepository,
            WorkflowNotifier workflowNotifier) {
        this.attendanceRepository = attendanceRepository;
        this.missingPunchRepository = missingPunchRepository;
        this.calculation = calculation;
        this.auditService = auditService;
        this.employeeRepository = employeeRepository;
        this.workflowNotifier = workflowNotifier;
    }

    @Override
    public String name() {
        return JobRun.MISSING_PUNCH_DETECTION;
    }

    @Override
    public int execute(UUID tenantId) {
        LocalDate date = calculation.tenantToday(tenantId).minusDays(1);
        List<AttendanceRecord> records = attendanceRepository.findForDate(date);
        int processed = 0;

        for (AttendanceRecord record : records) {
            if (record.getExpectedStartAt() == null
                    || record.getExpectedEndAt() == null) {
                continue;
            }
            boolean missingIn = record.getCheckInAt() == null;
            boolean missingOut = record.getCheckOutAt() == null;
            if (!missingIn && !missingOut) {
                continue;
            }
            if (EXCLUDED_STATUSES.contains(record.getAttendanceStatus())) {
                continue;
            }
            if (missingPunchRepository.existsForEmployeeAndDate(
                    record.getEmployeeId(), date)) {
                continue;
            }
            MissingPunch saved = missingPunchRepository.saveAndFlush(new MissingPunch(
                    tenantId,
                    record.getEmployeeId(),
                    record.getAttendanceId(),
                    date,
                    record.getExpectedStartAt(),
                    record.getExpectedEndAt(),
                    record.getCheckInAt(),
                    record.getCheckOutAt(),
                    SYSTEM_ACTOR));
            Employee employee = employeeRepository.findActiveById(record.getEmployeeId())
                    .orElse(null);
            workflowNotifier.notifyEmployeeManagerHr(
                    tenantId,
                    record.getEmployeeId(),
                    "MISSING_PUNCH_DETECTED",
                    "MISSING_PUNCH",
                    saved.getMissingPunchId(),
                    "/attendance/missing-punches",
                    Map.of(
                            "employeeName", employeeName(employee),
                            "date", date.toString()));
            processed++;
        }

        auditService.recordSystem(tenantId, "MISSING_PUNCH_DETECTION_JOB_RUN", "JOB_RUN",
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
}
