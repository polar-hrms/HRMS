package com.polar.hrms.scheduler.service;

import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.service.LeaveBalanceService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Annual leave carry-forward and expiry.
 *
 * <p>Runs once per calendar year per tenant, marked by
 * {@code last_carry_forward_run_at}. The previous year's remaining balance is
 * carried forward up to the policy cap; the remainder expires. Both movements
 * are ledger entries, so a later run cannot silently rewrite history.</p>
 */
@Component
public class LeaveCarryForwardJob implements TenantJob {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final EmployeeRepository employeeRepository;
    private final LeavePolicyRepository policyRepository;
    private final LeaveBalanceRepository balanceRepository;
    private final LeaveBalanceService balanceService;
    private final AttendanceCalculationService calculation;
    private final AuditService auditService;

    public LeaveCarryForwardJob(
            EmployeeRepository employeeRepository,
            LeavePolicyRepository policyRepository,
            LeaveBalanceRepository balanceRepository,
            LeaveBalanceService balanceService,
            AttendanceCalculationService calculation,
            AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.policyRepository = policyRepository;
        this.balanceRepository = balanceRepository;
        this.balanceService = balanceService;
        this.calculation = calculation;
        this.auditService = auditService;
    }

    @Override
    public String name() {
        return JobRun.LEAVE_CARRY_FORWARD;
    }

    @Override
    public int execute(UUID tenantId) {
        LocalDate today = calculation.tenantToday(tenantId);
        ZoneId zone = calculation.tenantZone(tenantId);
        Instant now = Instant.now();
        int fromYear = today.getYear() - 1;
        int toYear = today.getYear();
        List<Employee> employees = employeeRepository.findActiveEmployees();
        List<LeavePolicy> policies = policyRepository.findActiveForYear(
                LocalDate.of(fromYear, 1, 1), LocalDate.of(fromYear, 12, 31));
        int processed = 0;

        for (LeavePolicy policy : policies) {
            if (policy.getLastCarryForwardRunAt() != null
                    && policy.getLastCarryForwardRunAt().atZone(zone).getYear() == toYear) {
                continue;
            }
            for (Employee employee : employees) {
                if (policy.getApplicableWorkLocationId() != null
                        && !policy.getApplicableWorkLocationId()
                                .equals(employee.getWorkLocationId())) {
                    continue;
                }
                LeaveBalance previous = balanceRepository.findActiveByKey(
                                employee.getEmployeeId(),
                                policy.getLeaveTypeId(),
                                fromYear)
                        .orElse(null);
                if (previous == null
                        || previous.getBalanceDays().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal available = previous.getBalanceDays();
                BigDecimal carry = policy.isCarryForwardEnabled()
                        ? available.min(policy.getMaxCarryForwardDays())
                        : BigDecimal.ZERO;
                if (carry.compareTo(BigDecimal.ZERO) > 0) {
                    processed += balanceService.postCarryForward(
                            tenantId,
                            employee,
                            policy,
                            fromYear,
                            toYear,
                            carry,
                            today,
                            SYSTEM_ACTOR);
                }
                BigDecimal expiry = available.subtract(carry);
                if (expiry.compareTo(BigDecimal.ZERO) > 0) {
                    processed += balanceService.postExpiry(
                            tenantId,
                            employee,
                            policy,
                            fromYear,
                            expiry,
                            today,
                            SYSTEM_ACTOR);
                }
            }
            policy.markCarryForwardRun(now, SYSTEM_ACTOR);
            policyRepository.saveAndFlush(policy);
        }

        auditService.recordSystem(tenantId, "LEAVE_CARRY_FORWARD_JOB_RUN", "JOB_RUN",
                null, Map.of("jobName", name(), "processedCount", processed));
        return processed;
    }
}
