package com.polar.hrms.lev.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.dto.LeaveEncashmentCreateRequest;
import com.polar.hrms.lev.dto.LeaveEncashmentPolicyRequest;
import com.polar.hrms.lev.dto.LeaveEncashmentPolicyResponse;
import com.polar.hrms.lev.dto.LeaveEncashmentResponse;
import com.polar.hrms.lev.dto.LeaveEncashmentReviewRequest;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeaveEncashmentPolicy;
import com.polar.hrms.lev.entity.LeaveEncashmentRequest;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeaveEncashmentPolicyRepository;
import com.polar.hrms.lev.repository.LeaveEncashmentRequestRepository;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class LeaveEncashmentService {

    private final LeaveEncashmentPolicyRepository policyRepository;
    private final LeaveEncashmentRequestRepository requestRepository;
    private final LeaveTypeRepository typeRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveBalanceRepository balanceRepository;
    private final EmployeeRepository employeeRepository;
    private final LeaveBalanceService balanceService;
    private final LeaveWorkingDayService workingDayService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public LeaveEncashmentService(
            LeaveEncashmentPolicyRepository policyRepository,
            LeaveEncashmentRequestRepository requestRepository,
            LeaveTypeRepository typeRepository,
            LeavePolicyRepository leavePolicyRepository,
            LeaveBalanceRepository balanceRepository,
            EmployeeRepository employeeRepository,
            LeaveBalanceService balanceService,
            LeaveWorkingDayService workingDayService,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.policyRepository = policyRepository;
        this.requestRepository = requestRepository;
        this.typeRepository = typeRepository;
        this.leavePolicyRepository = leavePolicyRepository;
        this.balanceRepository = balanceRepository;
        this.employeeRepository = employeeRepository;
        this.balanceService = balanceService;
        this.workingDayService = workingDayService;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    public List<LeaveEncashmentPolicyResponse> listPolicies(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<LeaveEncashmentPolicy> policies = policyRepository.findAllVisible();
            Map<UUID, LeaveType> types = types(
                    policies.stream().map(LeaveEncashmentPolicy::getLeaveTypeId).toList());
            return policies.stream()
                    .map(policy -> toResponse(policy, types.get(policy.getLeaveTypeId())))
                    .toList();
        });
    }

    public LeaveEncashmentPolicyResponse createPolicy(
            LeaveEncashmentPolicyRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validatePolicy(request);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveType type = requireType(request.leaveTypeId());
            if (policyRepository.existsActiveForLeaveType(type.getLeaveTypeId(), null)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ENCASHMENT_POLICY_EXISTS",
                        "An active encashment policy already exists for this leave type");
            }
            LeaveEncashmentPolicy policy = new LeaveEncashmentPolicy(
                    tenantId,
                    type.getLeaveTypeId(),
                    request.maxEncashmentPercent(),
                    request.eligibilityMonths(),
                    request.encashmentRate().trim().toUpperCase(),
                    request.customRateAmount(),
                    normalizeApplicability(request.financialYearApplicability()),
                    actorId);
            if (request.active() != null && !request.active()) {
                policy.changeActive(false, actorId);
            }
            LeaveEncashmentPolicy saved = policyRepository.saveAndFlush(policy);
            auditService.record("LEAVE_ENCASHMENT_POLICY_UPDATED", "LEAVE_ENCASHMENT_POLICY",
                    saved.getEncashmentPolicyId(),
                    Map.of("leaveTypeId", saved.getLeaveTypeId()));
            return toResponse(saved, type);
        });
    }

    public LeaveEncashmentPolicyResponse updatePolicy(
            UUID policyId,
            LeaveEncashmentPolicyRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validatePolicy(request);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveEncashmentPolicy policy = policyRepository.findActiveById(policyId)
                    .orElseThrow(() -> LeaveValidation.notFound("Encashment policy"));
            LeaveType type = requireType(request.leaveTypeId());
            if (!policy.getLeaveTypeId().equals(request.leaveTypeId())) {
                throw LeaveValidation.validationError(
                        "An encashment policy cannot be moved to a different leave type");
            }
            if (policyRepository.existsActiveForLeaveType(
                    request.leaveTypeId(), policyId)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ENCASHMENT_POLICY_EXISTS",
                        "An active encashment policy already exists for this leave type");
            }
            policy.update(
                    request.maxEncashmentPercent(),
                    request.eligibilityMonths(),
                    request.encashmentRate().trim().toUpperCase(),
                    request.customRateAmount(),
                    normalizeApplicability(request.financialYearApplicability()),
                    request.active() == null ? policy.isActive() : request.active(),
                    actorId);
            LeaveEncashmentPolicy saved = policyRepository.saveAndFlush(policy);
            auditService.record("LEAVE_ENCASHMENT_POLICY_UPDATED", "LEAVE_ENCASHMENT_POLICY",
                    saved.getEncashmentPolicyId(),
                    Map.of("leaveTypeId", saved.getLeaveTypeId()));
            return toResponse(saved, type);
        });
    }

    public List<LeaveEncashmentResponse> listRequests(
            String status, UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<LeaveEncashmentRequest> requests =
                    requestRepository.search(normalizeStatus(status), employeeId);
            Map<UUID, Employee> employees = employees(requests);
            Map<UUID, LeaveType> types = types(
                    requests.stream().map(LeaveEncashmentRequest::getLeaveTypeId).toList());
            return requests.stream()
                    .map(request -> toResponse(
                            request,
                            employees.get(request.getEmployeeId()),
                            types.get(request.getLeaveTypeId())))
                    .toList();
        });
    }

    public LeaveEncashmentResponse createRequest(
            LeaveEncashmentCreateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(request.employeeId())
                    .orElseThrow(() -> LeaveValidation.notFound("Employee"));
            LeaveType type = requireType(request.leaveTypeId());
            LeaveEncashmentPolicy policy = policyRepository
                    .findActiveByLeaveType(type.getLeaveTypeId())
                    .orElseThrow(() -> LeaveValidation.validationError(
                            "No active encashment policy is configured for this leave type"));
            int year = request.balanceYear() == null
                    ? workingDayService.tenantToday(tenantId).getYear()
                    : request.balanceYear();
            ensureEligible(tenantId, employee, policy);
            if (requestRepository.existsLiveRequest(
                    employee.getEmployeeId(), type.getLeaveTypeId(), year)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ENCASHMENT_REQUEST_EXISTS",
                        "A live encashment request already exists for this leave type and year");
            }
            LeaveBalance balance = balanceRepository.findActiveByKey(
                            employee.getEmployeeId(), type.getLeaveTypeId(), year)
                    .orElseThrow(() -> LeaveValidation.validationError(
                            "No leave balance exists for the selected year"));
            BigDecimal maximum = balance.getBalanceDays()
                    .multiply(policy.getMaxEncashmentPercent())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
            if (request.daysRequested().compareTo(maximum) > 0) {
                throw LeaveValidation.validationError(
                        "You can encash at most " + maximum.toPlainString()
                                + " days under this policy");
            }
            LeaveEncashmentRequest entity = new LeaveEncashmentRequest(
                    tenantId,
                    employee.getEmployeeId(),
                    type.getLeaveTypeId(),
                    policy.getEncashmentPolicyId(),
                    year,
                    request.daysRequested().setScale(2, RoundingMode.UNNECESSARY),
                    actorId);
            entity.setRemarks(request.remarks());
            LeaveEncashmentRequest saved = requestRepository.saveAndFlush(entity);
            auditService.record("LEAVE_ENCASHMENT_REQUESTED", "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "daysRequested", saved.getDaysRequested()));
            workflowNotifier.notifyHrAndAdmins(
                    tenantId,
                    "LEAVE_ENCASHMENT_REQUESTED",
                    "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    "/leave/encashment",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "leaveTypeName", safe(type.getLeaveTypeName()),
                            "daysRequested", saved.getDaysRequested().toPlainString(),
                            "year", String.valueOf(saved.getBalanceYear())));
            return toResponse(saved, employee, type);
        });
    }

    public LeaveEncashmentResponse approve(
            UUID requestId,
            LeaveEncashmentReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = reviewRequest == null || reviewRequest.remarks() == null
                ? null : reviewRequest.remarks().trim();
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveEncashmentRequest entity = requirePending(requestId);
            Employee employee = employeeRepository.findActiveById(entity.getEmployeeId())
                    .orElseThrow(() -> LeaveValidation.notFound("Employee"));
            LeaveType type = requireType(entity.getLeaveTypeId());
            LeaveEncashmentPolicy encashmentPolicy = policyRepository
                    .findActiveByLeaveType(entity.getLeaveTypeId())
                    .orElseThrow(() -> LeaveValidation.validationError(
                            "The encashment policy is no longer active"));
            LeavePolicy leavePolicy = leavePolicyRepository
                    .findApplicable(
                            entity.getLeaveTypeId(),
                            employee.getWorkLocationId(),
                            employee.getEmployeeCategoryId(),
                            null,
                            null,
                            LocalDate.of(entity.getBalanceYear(), 1, 1))
                    .stream()
                    .findFirst()
                    .orElseThrow(LeaveValidation::leavePolicyMissing);
            LeaveBalance balance = balanceRepository.findActiveByKey(
                            employee.getEmployeeId(),
                            entity.getLeaveTypeId(),
                            entity.getBalanceYear())
                    .orElseThrow(() -> LeaveValidation.validationError(
                            "No leave balance exists for the selected year"));
            BigDecimal maximum = balance.getBalanceDays()
                    .multiply(encashmentPolicy.getMaxEncashmentPercent())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
            if (entity.getDaysRequested().compareTo(maximum) > 0) {
                throw LeaveValidation.validationError(
                        "The requested days exceed the current encashment limit of "
                                + maximum.toPlainString());
            }
            balanceService.encash(
                    tenantId,
                    employee,
                    entity.getLeaveTypeId(),
                    leavePolicy,
                    entity.getBalanceYear(),
                    entity.getEncashmentRequestId(),
                    entity.getDaysRequested(),
                    workingDayService.tenantToday(tenantId),
                    actorId);
            BigDecimal value = LeaveEncashmentPolicy.RATE_CUSTOM.equals(
                    encashmentPolicy.getEncashmentRate())
                    && encashmentPolicy.getCustomRateAmount() != null
                    ? encashmentPolicy.getCustomRateAmount()
                            .multiply(entity.getDaysRequested())
                            .setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
            entity.approve(actorId, value, remarks, actorId);
            LeaveEncashmentRequest saved = requestRepository.saveAndFlush(entity);
            auditService.record("LEAVE_ENCASHMENT_APPROVED", "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    Map.of(
                            "employeeId", saved.getEmployeeId(),
                            "daysRequested", saved.getDaysRequested(),
                            "encashmentValue", saved.getEncashmentValue()));
            workflowNotifier.notifyEmployee(
                    tenantId,
                    employee.getEmployeeId(),
                    "LEAVE_ENCASHMENT_APPROVED",
                    "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    "/leave/encashment",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "leaveTypeName", safe(type.getLeaveTypeName()),
                            "daysRequested", saved.getDaysRequested().toPlainString(),
                            "reason", remarks == null ? "" : remarks));
            return toResponse(saved, employee, type);
        });
    }

    public LeaveEncashmentResponse reject(
            UUID requestId,
            LeaveEncashmentReviewRequest reviewRequest,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = reviewRequest == null || reviewRequest.remarks() == null
                ? null : reviewRequest.remarks().trim();
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveEncashmentRequest entity = requirePending(requestId);
            Employee employee = employeeRepository.findActiveById(entity.getEmployeeId())
                    .orElse(null);
            LeaveType type = typeRepository.findActiveById(entity.getLeaveTypeId())
                    .orElse(null);
            entity.reject(actorId, remarks, actorId);
            LeaveEncashmentRequest saved = requestRepository.saveAndFlush(entity);
            auditService.record("LEAVE_ENCASHMENT_REJECTED", "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    Map.of("employeeId", saved.getEmployeeId()));
            workflowNotifier.notifyEmployee(
                    tenantId,
                    saved.getEmployeeId(),
                    "LEAVE_ENCASHMENT_REJECTED",
                    "LEAVE_ENCASHMENT_REQUEST",
                    saved.getEncashmentRequestId(),
                    "/leave/encashment",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "leaveTypeName", safe(type == null ? null : type.getLeaveTypeName()),
                            "daysRequested", saved.getDaysRequested().toPlainString(),
                            "reason", remarks == null ? "" : remarks));
            return toResponse(saved, employee, type);
        });
    }

    private void ensureEligible(
            UUID tenantId, Employee employee, LeaveEncashmentPolicy policy) {
        if (policy.getEligibilityMonths() <= 0 || employee.getDateOfJoining() == null) {
            return;
        }
        // WF-LEAVE-010: eligibility and ledger dates use the tenant-local day.
        long months = ChronoUnit.MONTHS.between(
                employee.getDateOfJoining(), workingDayService.tenantToday(tenantId));
        if (months < policy.getEligibilityMonths()) {
            throw LeaveValidation.validationError(
                    "This policy requires at least " + policy.getEligibilityMonths()
                            + " months of service");
        }
    }

    private void validatePolicy(LeaveEncashmentPolicyRequest request) {
        String rate = request.encashmentRate() == null
                ? "" : request.encashmentRate().trim().toUpperCase();
        if (!Set.of(
                LeaveEncashmentPolicy.RATE_BASIC,
                LeaveEncashmentPolicy.RATE_GROSS,
                LeaveEncashmentPolicy.RATE_CUSTOM).contains(rate)) {
            throw LeaveValidation.validationError(
                    "Encashment rate must be BASIC, GROSS or CUSTOM");
        }
        if (LeaveEncashmentPolicy.RATE_CUSTOM.equals(rate)
                && (request.customRateAmount() == null
                    || request.customRateAmount().compareTo(BigDecimal.ZERO) <= 0)) {
            throw LeaveValidation.validationError(
                    "A positive custom rate amount is required for CUSTOM encashment");
        }
        String applicability = normalizeApplicability(
                request.financialYearApplicability());
        if (!"CURRENT_YEAR".equals(applicability)
                && !"CARRY_FORWARD_ONLY".equals(applicability)) {
            throw LeaveValidation.validationError(
                    "Financial year applicability must be CURRENT_YEAR or CARRY_FORWARD_ONLY");
        }
    }

    private String normalizeApplicability(String value) {
        return value == null || value.isBlank()
                ? "CURRENT_YEAR"
                : value.trim().toUpperCase();
    }

    private LeaveEncashmentRequest requirePending(UUID requestId) {
        LeaveEncashmentRequest entity = requestRepository.findActiveByIdForUpdate(requestId)
                .orElseThrow(() -> LeaveValidation.notFound("Encashment request"));
        if (!LeaveEncashmentRequest.STATUS_PENDING.equals(entity.getRequestStatus())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "ENCASHMENT_REQUEST_NOT_PENDING",
                    "Only pending encashment requests can be reviewed");
        }
        return entity;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase();
        if (!Set.of(
                LeaveEncashmentRequest.STATUS_PENDING,
                LeaveEncashmentRequest.STATUS_APPROVED,
                LeaveEncashmentRequest.STATUS_REJECTED,
                LeaveEncashmentRequest.STATUS_PROCESSED).contains(normalized)) {
            throw LeaveValidation.validationError("Unknown encashment status");
        }
        return normalized;
    }

    private LeaveType requireType(UUID leaveTypeId) {
        LeaveType type = typeRepository.findActiveById(leaveTypeId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
        if (!type.isActive()) {
            throw LeaveValidation.validationError("The selected leave type is inactive");
        }
        return type;
    }

    private Map<UUID, LeaveType> types(List<UUID> ids) {
        Set<UUID> distinct = new HashSet<>(ids);
        Map<UUID, LeaveType> types = new HashMap<>();
        if (!distinct.isEmpty()) {
            for (LeaveType type : typeRepository.findAllById(distinct)) {
                types.put(type.getLeaveTypeId(), type);
            }
        }
        return types;
    }

    private Map<UUID, Employee> employees(List<LeaveEncashmentRequest> requests) {
        Set<UUID> ids = new HashSet<>();
        for (LeaveEncashmentRequest request : requests) {
            ids.add(request.getEmployeeId());
        }
        Map<UUID, Employee> employees = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Employee employee : employeeRepository.findActiveByIds(ids)) {
                employees.put(employee.getEmployeeId(), employee);
            }
        }
        return employees;
    }

    private LeaveEncashmentPolicyResponse toResponse(
            LeaveEncashmentPolicy policy, LeaveType type) {
        return new LeaveEncashmentPolicyResponse(
                policy.getEncashmentPolicyId(),
                policy.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                policy.getMaxEncashmentPercent(),
                policy.getEligibilityMonths(),
                policy.getEncashmentRate(),
                policy.getCustomRateAmount(),
                policy.getFinancialYearApplicability(),
                policy.isActive(),
                policy.getCreatedAt(),
                policy.getUpdatedAt());
    }

    private LeaveEncashmentResponse toResponse(
            LeaveEncashmentRequest request, Employee employee, LeaveType type) {
        return new LeaveEncashmentResponse(
                request.getEncashmentRequestId(),
                request.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                request.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                request.getBalanceYear(),
                request.getDaysRequested(),
                request.getEncashmentValue(),
                request.getRequestStatus(),
                request.getRequestedAt(),
                request.getApprovedBy(),
                request.getApprovedAt(),
                request.getReviewRemarks());
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String employeeName(Employee employee) {
        if (employee == null) {
            return null;
        }
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        String name = (first + " " + last).trim();
        return name.isEmpty() ? null : name;
    }
}
