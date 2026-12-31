package com.polar.hrms.lev.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.dto.CompOffAdjustRequest;
import com.polar.hrms.lev.dto.LeaveBalanceAdjustRequest;
import com.polar.hrms.lev.dto.LeaveBalanceInitializeResponse;
import com.polar.hrms.lev.dto.LeaveBalanceResponse;
import com.polar.hrms.lev.dto.LeaveLedgerResponse;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeaveLedger;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.mapper.LeaveMapper;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeaveLedgerRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class LeaveBalanceService {

    private final LeaveBalanceRepository balanceRepository;
    private final LeaveLedgerRepository ledgerRepository;
    private final LeaveTypeRepository typeRepository;
    private final EmployeeRepository employeeRepository;
    private final LeavePolicyService policyService;
    private final LeaveAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public LeaveBalanceService(
            LeaveBalanceRepository balanceRepository,
            LeaveLedgerRepository ledgerRepository,
            LeaveTypeRepository typeRepository,
            EmployeeRepository employeeRepository,
            LeavePolicyService policyService,
            LeaveAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.balanceRepository = balanceRepository;
        this.ledgerRepository = ledgerRepository;
        this.typeRepository = typeRepository;
        this.employeeRepository = employeeRepository;
        this.policyService = policyService;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    public List<LeaveBalanceResponse> my(int year, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        validateYear(year);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            List<LeaveBalance> balances =
                    balanceRepository.findForEmployeeYear(self.getEmployeeId(), year);
            Map<UUID, LeaveType> types = typeMap(
                    balances.stream().map(LeaveBalance::getLeaveTypeId).toList());
            return balances.stream()
                    .map(balance -> LeaveMapper.toResponse(
                            balance, self, types.get(balance.getLeaveTypeId())))
                    .toList();
        });
    }

    public List<LeaveBalanceResponse> list(
            int year,
            UUID employeeId,
            UUID leaveTypeId,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        validateYear(year);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<LeaveBalance> balances;
            if (employeeId != null) {
                Employee target = employeeRepository.findActiveById(employeeId)
                        .orElseThrow(() -> LeaveValidation.notFound("Employee"));
                accessGuard.requireBalanceRead(target, principal);
                balances = balanceRepository.searchTenant(
                        year, employeeId, leaveTypeId);
            } else if (accessGuard.hasAuthority(LeaveAccessGuard.BALANCE_READ)
                    || accessGuard.hasAuthority(LeaveAccessGuard.BALANCE_ADJUST)) {
                balances = balanceRepository.searchTenant(year, null, leaveTypeId);
            } else if (accessGuard.hasAuthority(LeaveAccessGuard.BALANCE_TEAM_READ)) {
                Set<UUID> scoped = accessGuard.balanceEmployeeIds(principal);
                balances = scoped == null || scoped.isEmpty()
                        ? List.of()
                        : balanceRepository.searchScoped(year, scoped, leaveTypeId);
            } else {
                Employee self = accessGuard.requireSelf(principal);
                balances = balanceRepository.searchTenant(
                        year, self.getEmployeeId(), leaveTypeId);
            }
            Map<UUID, Employee> employees = employeeMap(balances);
            Map<UUID, LeaveType> types = typeMap(
                    balances.stream().map(LeaveBalance::getLeaveTypeId).toList());
            return balances.stream()
                    .map(balance -> LeaveMapper.toResponse(
                            balance,
                            employees.get(balance.getEmployeeId()),
                            types.get(balance.getLeaveTypeId())))
                    .toList();
        });
    }

    public LeaveBalanceResponse get(UUID leaveBalanceId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveBalance balance = loadBalance(leaveBalanceId);
            Employee employee = loadEmployee(balance.getEmployeeId());
            accessGuard.requireBalanceRead(employee, principal);
            LeaveType type = typeRepository.findActiveById(balance.getLeaveTypeId())
                    .orElse(null);
            return LeaveMapper.toResponse(balance, employee, type);
        });
    }

    public List<LeaveLedgerResponse> ledger(
            UUID leaveBalanceId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveBalance balance = loadBalance(leaveBalanceId);
            Employee employee = loadEmployee(balance.getEmployeeId());
            accessGuard.requireBalanceRead(employee, principal);
            return ledgerRepository.findForBalance(
                            balance.getEmployeeId(),
                            balance.getLeaveTypeId(),
                            balance.getBalanceYear())
                    .stream()
                    .map(LeaveMapper::toResponse)
                    .toList();
        });
    }

    public LeaveBalanceInitializeResponse initialize(
            int year, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validateYear(year);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<Employee> employees = employeeRepository.findActiveEmployees();
            List<LeaveType> types = typeRepository.findAllVisible(true);
            int created = 0;
            int skipped = 0;
            for (Employee employee : employees) {
                for (LeaveType type : types) {
                    LeavePolicy policy = policyService.applicablePolicyForYear(
                            type.getLeaveTypeId(), employee.getWorkLocationId(), year);
                    if (policy == null) {
                        continue;
                    }
                    if (balanceRepository.existsActiveByKey(
                            employee.getEmployeeId(), type.getLeaveTypeId(), year)) {
                        skipped++;
                        continue;
                    }
                    createBalance(
                            tenantId,
                            employee,
                            type.getLeaveTypeId(),
                            year,
                            openingDays(policy),
                            actorId);
                    created++;
                }
            }
            return new LeaveBalanceInitializeResponse(year, created, skipped);
        });
    }

    public LeaveBalanceResponse adjust(
            UUID leaveBalanceId,
            LeaveBalanceAdjustRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        BigDecimal days = LeaveValidation.normalizeDays(request.days(), "Adjustment amount");
        if (days.compareTo(BigDecimal.ZERO) == 0) {
            throw LeaveValidation.balanceAdjustmentZero();
        }
        String reason = LeaveValidation.requireReason(request.reason());
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveBalance balance = balanceRepository.findActiveByIdForUpdate(leaveBalanceId)
                    .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
            Employee employee = loadEmployee(balance.getEmployeeId());
            LeaveType type = typeRepository.findActiveById(balance.getLeaveTypeId())
                    .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
            LocalDate effectiveDate = request.effectiveDate() == null
                    ? LocalDate.now()
                    : request.effectiveDate();
            if (effectiveDate.getYear() != balance.getBalanceYear()) {
                throw LeaveValidation.validationError(
                        "Adjustment effective date must be in the balance year");
            }
            BigDecimal newBalance = balance.getBalanceDays().add(days);
            if (newBalance.compareTo(BigDecimal.ZERO) < 0) {
                LeavePolicy policy = policyService.applicablePolicyForYear(
                        balance.getLeaveTypeId(),
                        employee.getWorkLocationId(),
                        balance.getBalanceYear());
                if (policy == null) {
                    policy = policyService.applicablePolicy(
                            balance.getLeaveTypeId(),
                            employee,
                            effectiveDate);
                }
                if (!policy.isAllowsNegativeBalance()) {
                    throw LeaveValidation.insufficientBalance(
                            balance.getBalanceDays(), days.negate());
                }
            }

            LeaveLedger ledger = new LeaveLedger(
                    tenantId,
                    balance.getEmployeeId(),
                    balance.getLeaveTypeId(),
                    balance.getBalanceYear(),
                    LeaveLedger.ENTRY_ADJUSTMENT,
                    days,
                    LeaveLedger.REFERENCE_MANUAL,
                    balance.getLeaveBalanceId(),
                    effectiveDate,
                    reason,
                    actorId);
            ledgerRepository.saveAndFlush(ledger);
            balance.addAdjustedDays(days, actorId);
            balance.setBalanceFromLedger(
                    ledgerRepository.sumAmounts(
                            balance.getEmployeeId(),
                            balance.getLeaveTypeId(),
                            balance.getBalanceYear()),
                    actorId);
            LeaveBalance saved = balanceRepository.saveAndFlush(balance);
            auditService.record("LEAVE_BALANCE_ADJUSTED", "LEAVE_BALANCE",
                    saved.getLeaveBalanceId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "leaveTypeId", saved.getLeaveTypeId(),
                            "days", days));
            return LeaveMapper.toResponse(saved, employee, type);
        });
    }

    /**
     * GAP-M6-08: HR manually grants comp-off days (for example worked holidays
     * without an overtime entry). Posts an auditable ACCRUAL ledger row,
     * rejects non-positive days and duplicate grants on the same date, and
     * notifies the employee.
     */
    public LeaveBalanceResponse adjustCompOff(
            UUID employeeId, CompOffAdjustRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        BigDecimal days = LeaveValidation.normalizeDays(request.days(), "Comp-off days");
        if (days.compareTo(BigDecimal.ZERO) <= 0) {
            throw LeaveValidation.validationError("Comp-off days must be greater than zero");
        }
        String reason = LeaveValidation.requireReason(request.reason());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            LeaveType type = typeRepository.findActiveByCode("COMPENSATORY")
                    .orElseThrow(() -> LeaveValidation.notFound("Compensatory off leave type"));
            LocalDate effectiveDate = request.effectiveDate() == null
                    ? LocalDate.now()
                    : request.effectiveDate();
            LocalDate expiryDate = request.expiryDate();
            if (expiryDate != null && expiryDate.isBefore(effectiveDate)) {
                throw LeaveValidation.validationError(
                        "Expiry date cannot be before the effective date");
            }
            if (ledgerRepository.existsEntryOnDate(employee.getEmployeeId(),
                    type.getLeaveTypeId(), LeaveLedger.ENTRY_ACCRUAL, effectiveDate)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "COMP_OFF_ALREADY_GRANTED",
                        "Comp-off is already credited for this employee and date");
            }
            int year = effectiveDate.getYear();
            LeavePolicy policy = policyService.applicablePolicyForYear(
                    type.getLeaveTypeId(), employee.getWorkLocationId(), year);
            if (policy == null) {
                throw LeaveValidation.validationError(
                        "No applicable leave policy exists for compensatory off");
            }
            LeaveBalance balance = ensureBalance(
                    tenantId, employee, type.getLeaveTypeId(), policy, year, actorId);
            balance = balanceRepository.findActiveByKeyForUpdate(
                    employee.getEmployeeId(), type.getLeaveTypeId(), year)
                    .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
            String note = "Manual comp-off: " + reason
                    + (expiryDate == null ? "" : "; expires " + expiryDate);
            LeaveLedger ledger = new LeaveLedger(
                    tenantId,
                    employee.getEmployeeId(),
                    type.getLeaveTypeId(),
                    year,
                    LeaveLedger.ENTRY_ACCRUAL,
                    days,
                    LeaveLedger.REFERENCE_MANUAL,
                    balance.getLeaveBalanceId(),
                    effectiveDate,
                    note,
                    actorId);
            ledgerRepository.saveAndFlush(ledger);
            balance.addAccruedDays(days, actorId);
            balance.setBalanceFromLedger(
                    ledgerRepository.sumAmounts(
                            employee.getEmployeeId(), type.getLeaveTypeId(), year),
                    actorId);
            LeaveBalance saved = balanceRepository.saveAndFlush(balance);
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("employeeId", employee.getEmployeeId().toString());
            metadata.put("leaveTypeId", type.getLeaveTypeId().toString());
            metadata.put("days", days);
            if (expiryDate != null) {
                metadata.put("expiryDate", expiryDate.toString());
            }
            auditService.record("COMP_OFF_ADJUSTED", "LEAVE_BALANCE",
                    saved.getLeaveBalanceId(), metadata);
            workflowNotifier.notifyEmployee(
                    tenantId,
                    employee.getEmployeeId(),
                    "COMP_OFF_ADJUSTED",
                    "LEAVE_BALANCE",
                    saved.getLeaveBalanceId(),
                    "/dashboard/leave/balances",
                    Map.of("days", days.stripTrailingZeros().toPlainString()));
            return LeaveMapper.toResponse(saved, employee, type);
        });
    }

    /**
     * Ensures a yearly balance row exists. Called inside the request and
     * approval transactions; creating the balance is not an accrual run, it
     * simply records the applicable policy entitlement as the opening ledger
     * entry for the year.
     */
    public LeaveBalance ensureBalance(
            UUID tenantId,
            Employee employee,
            UUID leaveTypeId,
            LeavePolicy policy,
            int year,
            UUID actorId) {
        return balanceRepository.findActiveByKey(
                        employee.getEmployeeId(), leaveTypeId, year)
                .orElseGet(() -> createBalance(
                        tenantId,
                        employee,
                        leaveTypeId,
                        year,
                        openingDays(policy),
                        actorId));
    }

    /**
     * Accrual policies start from zero and build the entitlement over time;
     * non-accrual policies post the full entitlement as the opening entry, as
     * in Phase 7.
     */
    private BigDecimal openingDays(LeavePolicy policy) {
        return LeavePolicy.ACCRUAL_NONE.equals(policy.getAccrualFrequency())
                ? policy.getAnnualEntitlementDays()
                : BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * Posts one scheduled accrual for the policy's current period. Called
     * inside the tenant job transaction. Returns 1 when a ledger entry was
     * written and 0 when the annual entitlement is already fully accrued.
     */
    public int postAccrual(
            UUID tenantId,
            Employee employee,
            LeavePolicy policy,
            int year,
            LocalDate effectiveDate,
            UUID actorId) {
        ensureBalance(
                tenantId, employee, policy.getLeaveTypeId(), policy, year, actorId);
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        BigDecimal amount = accrualAmount(policy);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        if (balance.getAccruedDays().add(amount)
                .compareTo(policy.getAnnualEntitlementDays()) > 0) {
            return 0;
        }
        LeaveLedger ledger = new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                policy.getLeaveTypeId(),
                year,
                LeaveLedger.ENTRY_ACCRUAL,
                amount,
                LeaveLedger.REFERENCE_SYSTEM,
                balance.getLeaveBalanceId(),
                effectiveDate,
                "Scheduled " + policy.getAccrualFrequency().toLowerCase(Locale.ROOT) + " accrual",
                actorId);
        ledgerRepository.saveAndFlush(ledger);
        balance.addAccruedDays(amount, actorId);
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year),
                actorId);
        balanceRepository.saveAndFlush(balance);
        return 1;
    }

    /**
     * Posts a compensatory-off credit. Unlike scheduled accrual this is not
     * capped by the annual entitlement: entitlement is the regular allowance,
     * while comp-off is earned by working a holiday or weekly off.
     */
    public int creditCompOff(
            UUID tenantId,
            Employee employee,
            LeavePolicy policy,
            int year,
            BigDecimal days,
            LocalDate effectiveDate,
            LocalDate expiryDate,
            UUID actorId) {
        ensureBalance(tenantId, employee, policy.getLeaveTypeId(), policy, year, actorId);
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        String note = expiryDate == null
                ? "Compensatory off earned"
                : "Compensatory off earned; expires " + expiryDate;
        LeaveLedger ledger = new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                policy.getLeaveTypeId(),
                year,
                LeaveLedger.ENTRY_ACCRUAL,
                days,
                LeaveLedger.REFERENCE_SYSTEM,
                balance.getLeaveBalanceId(),
                effectiveDate,
                note,
                actorId);
        ledgerRepository.saveAndFlush(ledger);
        balance.addAccruedDays(days, actorId);
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year),
                actorId);
        balanceRepository.saveAndFlush(balance);
        return 1;
    }

    /**
     * Posts an approved encashment. The ledger amount is negative and the
     * request id is the reference, so the append-only history explains every
     * balance change.
     */
    public LeaveBalance encash(
            UUID tenantId,
            Employee employee,
            UUID leaveTypeId,
            LeavePolicy policy,
            int year,
            UUID encashmentRequestId,
            BigDecimal days,
            LocalDate effectiveDate,
            UUID actorId) {
        ensureBalance(tenantId, employee, leaveTypeId, policy, year, actorId);
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), leaveTypeId, year)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        LeaveLedger ledger = new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                leaveTypeId,
                year,
                LeaveLedger.ENTRY_ENCASHMENT,
                days.negate(),
                LeaveLedger.REFERENCE_ENCASHMENT_REQUEST,
                encashmentRequestId,
                effectiveDate,
                "Leave encashment request " + encashmentRequestId,
                actorId);
        ledgerRepository.saveAndFlush(ledger);
        balance.addUsedDays(days, actorId);
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), leaveTypeId, year),
                actorId);
        return balanceRepository.saveAndFlush(balance);
    }

    /**
     * Moves unused days from one year to the next. Both sides of the movement
     * are ledger entries so each year's balance remains explainable.
     */
    public int postCarryForward(
            UUID tenantId,
            Employee employee,
            LeavePolicy policy,
            int fromYear,
            int toYear,
            BigDecimal carryDays,
            LocalDate effectiveDate,
            UUID actorId) {
        if (carryDays.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        ensureBalance(tenantId, employee, policy.getLeaveTypeId(), policy, toYear, actorId);
        LeaveBalance previous = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), fromYear)
                .orElse(null);
        if (previous != null) {
            ledgerRepository.saveAndFlush(new LeaveLedger(
                    tenantId,
                    employee.getEmployeeId(),
                    policy.getLeaveTypeId(),
                    fromYear,
                    LeaveLedger.ENTRY_CARRY_FORWARD_OUT,
                    carryDays.negate(),
                    LeaveLedger.REFERENCE_SYSTEM,
                    previous.getLeaveBalanceId(),
                    effectiveDate,
                    "Carried forward to " + toYear,
                    actorId));
            previous.setBalanceFromLedger(
                    ledgerRepository.sumAmounts(
                            employee.getEmployeeId(), policy.getLeaveTypeId(), fromYear),
                    actorId);
            balanceRepository.saveAndFlush(previous);
        }
        LeaveBalance current = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), toYear)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        ledgerRepository.saveAndFlush(new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                policy.getLeaveTypeId(),
                toYear,
                LeaveLedger.ENTRY_CARRY_FORWARD_IN,
                carryDays,
                LeaveLedger.REFERENCE_SYSTEM,
                current.getLeaveBalanceId(),
                effectiveDate,
                "Carried forward from " + fromYear,
                actorId));
        current.addCarriedForwardDays(carryDays, actorId);
        current.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), toYear),
                actorId);
        balanceRepository.saveAndFlush(current);
        return 1;
    }

    /** Posts an expiry as a negative ledger amount for the given year. */
    public int postExpiry(
            UUID tenantId,
            Employee employee,
            LeavePolicy policy,
            int year,
            BigDecimal days,
            LocalDate effectiveDate,
            UUID actorId) {
        if (days.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year)
                .orElse(null);
        if (balance == null) {
            return 0;
        }
        ledgerRepository.saveAndFlush(new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                policy.getLeaveTypeId(),
                year,
                LeaveLedger.ENTRY_EXPIRY,
                days.negate(),
                LeaveLedger.REFERENCE_SYSTEM,
                balance.getLeaveBalanceId(),
                effectiveDate,
                "Unused leave expired after " + year,
                actorId));
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), policy.getLeaveTypeId(), year),
                actorId);
        balanceRepository.saveAndFlush(balance);
        return 1;
    }

    public BigDecimal accrualAmount(LeavePolicy policy) {
        int divisor = switch (policy.getAccrualFrequency()) {
            case LeavePolicy.ACCRUAL_MONTHLY -> 12;
            case LeavePolicy.ACCRUAL_QUARTERLY -> 4;
            case LeavePolicy.ACCRUAL_YEARLY -> 1;
            default -> 0;
        };
        if (divisor == 0) {
            return BigDecimal.ZERO;
        }
        return policy.getAnnualEntitlementDays()
                .divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_UP);
    }

    public LeaveBalance deduct(
            UUID tenantId,
            Employee employee,
            UUID leaveTypeId,
            LeavePolicy policy,
            int year,
            UUID leaveRequestId,
            BigDecimal days,
            LocalDate effectiveDate,
            UUID actorId) {
        ensureBalance(tenantId, employee, leaveTypeId, policy, year, actorId);
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), leaveTypeId, year)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        BigDecimal newBalance = balance.getBalanceDays().subtract(days);
        if (newBalance.compareTo(BigDecimal.ZERO) < 0
                && !policy.isAllowsNegativeBalance()) {
            throw LeaveValidation.insufficientBalance(balance.getBalanceDays(), days);
        }

        LeaveLedger ledger = new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                leaveTypeId,
                year,
                LeaveLedger.ENTRY_DEDUCTION,
                days.negate(),
                LeaveLedger.REFERENCE_LEAVE_REQUEST,
                leaveRequestId,
                effectiveDate,
                "Approved leave request " + leaveRequestId,
                actorId);
        ledgerRepository.saveAndFlush(ledger);
        balance.addUsedDays(days, actorId);
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), leaveTypeId, year),
                actorId);
        return balanceRepository.saveAndFlush(balance);
    }

    /**
     * GAP-M6-05: refunds days deducted by an approved leave request that is now
     * cancelled. The ledger row is the source of truth for the balance cache.
     */
    public LeaveBalance refund(
            UUID tenantId,
            Employee employee,
            UUID leaveTypeId,
            LeavePolicy policy,
            int year,
            UUID leaveRequestId,
            BigDecimal days,
            LocalDate effectiveDate,
            UUID actorId) {
        ensureBalance(tenantId, employee, leaveTypeId, policy, year, actorId);
        LeaveBalance balance = balanceRepository.findActiveByKeyForUpdate(
                        employee.getEmployeeId(), leaveTypeId, year)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
        LeaveLedger ledger = new LeaveLedger(
                tenantId,
                employee.getEmployeeId(),
                leaveTypeId,
                year,
                LeaveLedger.ENTRY_REFUND,
                days,
                LeaveLedger.REFERENCE_LEAVE_REQUEST,
                leaveRequestId,
                effectiveDate,
                "Cancelled approved leave request " + leaveRequestId + " refund",
                actorId);
        ledgerRepository.saveAndFlush(ledger);
        balance.removeUsedDays(days, actorId);
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        employee.getEmployeeId(), leaveTypeId, year),
                actorId);
        return balanceRepository.saveAndFlush(balance);
    }

    private LeaveBalance createBalance(
            UUID tenantId,
            Employee employee,
            UUID leaveTypeId,
            int year,
            BigDecimal openingDays,
            UUID actorId) {
        LeaveBalance balance = new LeaveBalance(
                tenantId,
                employee.getEmployeeId(),
                leaveTypeId,
                year,
                openingDays,
                actorId);
        LeaveBalance saved = balanceRepository.saveAndFlush(balance);
        // Accrual policies open at zero. The ledger rejects zero-amount rows,
        // and there is nothing to record until the first accrual posts.
        if (openingDays.compareTo(BigDecimal.ZERO) != 0) {
            LeaveLedger ledger = new LeaveLedger(
                    tenantId,
                    employee.getEmployeeId(),
                    leaveTypeId,
                    year,
                    LeaveLedger.ENTRY_OPENING,
                    openingDays,
                    LeaveLedger.REFERENCE_SYSTEM,
                    saved.getLeaveBalanceId(),
                    LocalDate.of(year, 1, 1),
                    "Opening entitlement for " + year,
                    actorId);
            ledgerRepository.saveAndFlush(ledger);
        }
        return balanceRepository.saveAndFlush(recomputeFromLedger(saved, actorId));
    }

    /**
     * The balance row is only a cache of the append-only ledger (D-42). Even a
     * freshly initialized row is reconciled, so an opening entry can never
     * overwrite deductions that already exist for the year.
     */
    private LeaveBalance recomputeFromLedger(LeaveBalance balance, UUID actorId) {
        balance.setBalanceFromLedger(
                ledgerRepository.sumAmounts(
                        balance.getEmployeeId(),
                        balance.getLeaveTypeId(),
                        balance.getBalanceYear()),
                actorId);
        return balance;
    }

    private LeaveBalance loadBalance(UUID leaveBalanceId) {
        return balanceRepository.findActiveById(leaveBalanceId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave balance"));
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> LeaveValidation.notFound("Employee"));
    }

    private Map<UUID, Employee> employeeMap(List<LeaveBalance> balances) {
        Set<UUID> ids = balances.stream()
                .map(LeaveBalance::getEmployeeId)
                .collect(Collectors.toCollection(HashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employeeRepository.findActiveByIds(ids).stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Function.identity()));
    }

    private Map<UUID, LeaveType> typeMap(Collection<UUID> typeIds) {
        List<UUID> distinct = typeIds.stream().distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return typeRepository.findAllById(distinct).stream()
                .collect(Collectors.toMap(LeaveType::getLeaveTypeId, Function.identity()));
    }

    private void validateYear(int year) {
        if (year < 2000 || year > 2100) {
            throw LeaveValidation.validationError("Year must be between 2000 and 2100");
        }
    }
}
