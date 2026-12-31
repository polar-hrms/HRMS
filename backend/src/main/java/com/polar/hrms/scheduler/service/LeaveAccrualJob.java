package com.polar.hrms.scheduler.service;

import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.service.LeaveBalanceService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Posts one ACCRUAL ledger entry per applicable policy period (D-58).
 *
 * <p>Idempotency is enforced by lev_leave_policies.last_accrual_run_at: a
 * second run inside the same month/quarter/year is a no-op. Accrual is a
 * simple period post, not a full accrual engine.</p>
 */
@Component
public class LeaveAccrualJob implements TenantJob {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final EmployeeRepository employeeRepository;
    private final LeavePolicyRepository policyRepository;
    private final LeaveBalanceService balanceService;
    private final AttendanceCalculationService calculation;
    private final AuditService auditService;

    public LeaveAccrualJob(
            EmployeeRepository employeeRepository,
            LeavePolicyRepository policyRepository,
            LeaveBalanceService balanceService,
            AttendanceCalculationService calculation,
            AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.policyRepository = policyRepository;
        this.balanceService = balanceService;
        this.calculation = calculation;
        this.auditService = auditService;
    }

    @Override
    public String name() {
        return JobRun.LEAVE_ACCRUAL;
    }

    @Override
    public int execute(UUID tenantId) {
        LocalDate today = calculation.tenantToday(tenantId);
        ZoneId zone = calculation.tenantZone(tenantId);
        Instant now = Instant.now();
        List<Employee> employees = employeeRepository.findActiveEmployees();
        List<LeavePolicy> policies = policyRepository.findActiveForYear(
                LocalDate.of(today.getYear(), 1, 1),
                LocalDate.of(today.getYear(), 12, 31));
        int processed = 0;

        for (LeavePolicy policy : policies) {
            if (LeavePolicy.ACCRUAL_NONE.equals(policy.getAccrualFrequency())) {
                continue;
            }
            if (policy.getEffectiveFrom().isAfter(today)) {
                continue;
            }
            if (policy.getEffectiveTo() != null && policy.getEffectiveTo().isBefore(today)) {
                continue;
            }
            if (!isDue(policy, now, zone, today)) {
                continue;
            }
            for (Employee employee : employees) {
                if (policy.getApplicableWorkLocationId() != null
                        && !policy.getApplicableWorkLocationId()
                                .equals(employee.getWorkLocationId())) {
                    continue;
                }
                processed += balanceService.postAccrual(
                        tenantId, employee, policy, today.getYear(), today, SYSTEM_ACTOR);
            }
            policy.markAccrualRun(now, SYSTEM_ACTOR);
            policyRepository.saveAndFlush(policy);
        }

        auditService.recordSystem(tenantId, "LEAVE_ACCRUAL_JOB_RUN", "JOB_RUN", null,
                Map.of("jobName", name(), "processedCount", processed));
        return processed;
    }

    private boolean isDue(
            LeavePolicy policy, Instant now, ZoneId zone, LocalDate today) {
        Instant last = policy.getLastAccrualRunAt();
        if (last == null) {
            return true;
        }
        ZonedDateTime lastAt = last.atZone(zone);
        LocalDate lastDate = lastAt.toLocalDate();
        return switch (policy.getAccrualFrequency()) {
            case LeavePolicy.ACCRUAL_MONTHLY ->
                    lastDate.getYear() != today.getYear()
                            || lastDate.getMonthValue() != today.getMonthValue();
            case LeavePolicy.ACCRUAL_QUARTERLY ->
                    lastDate.getYear() != today.getYear()
                            || quarter(lastDate) != quarter(today);
            case LeavePolicy.ACCRUAL_YEARLY -> lastDate.getYear() != today.getYear();
            default -> false;
        };
    }

    private int quarter(LocalDate date) {
        return (date.getMonthValue() - 1) / 3 + 1;
    }
}
