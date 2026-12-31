package com.polar.hrms.lev.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.dto.LeaveDelegationRequest;
import com.polar.hrms.lev.dto.LeaveDelegationResponse;
import com.polar.hrms.lev.entity.LeaveApprovalDelegation;
import com.polar.hrms.lev.entity.LeaveApprovalStage;
import com.polar.hrms.lev.repository.LeaveApprovalDelegationRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M6-04: time-boxed approval delegations. A delegate can only act on a
 * stage when the delegator is the natural approver of that stage for the
 * request's employee and the delegation covers the tenant-local date.
 */
@Service
public class LeaveDelegationService {

    public static final String PERMISSION = "LEAVE_REQUEST_APPROVE";
    private static final int MAX_CHAIN_DEPTH = 50;

    private final LeaveApprovalDelegationRepository repository;
    private final EmployeeRepository employeeRepository;
    private final TeamLeadLookup teamLeadLookup;
    private final LeaveWorkingDayService workingDayService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;
    private final JdbcTemplate jdbcTemplate;

    public LeaveDelegationService(
            LeaveApprovalDelegationRepository repository,
            EmployeeRepository employeeRepository,
            TeamLeadLookup teamLeadLookup,
            LeaveWorkingDayService workingDayService,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.employeeRepository = employeeRepository;
        this.teamLeadLookup = teamLeadLookup;
        this.workingDayService = workingDayService;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<LeaveDelegationResponse> list(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = requireEmployee(principal);
            return repository.findVisibleTo(self.getEmployeeId()).stream()
                    .map(this::toResponse)
                    .toList();
        });
    }

    public LeaveDelegationResponse create(
            LeaveDelegationRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        if (request == null || request.delegateEmployeeId() == null
                || request.startDate() == null || request.endDate() == null) {
            throw LeaveValidation.validationError(
                    "Delegate employee, start date and end date are required");
        }
        if (request.startDate().isAfter(request.endDate())) {
            throw LeaveValidation.validationError(
                    "The start date must be on or before the end date");
        }
        String reason = LeaveValidation.normalizeOptional(request.reason());
        if (reason != null && reason.length() > 500) {
            throw LeaveValidation.validationError("Reason must be at most 500 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee delegator = requireEmployee(principal);
            if (delegator.getEmployeeId().equals(request.delegateEmployeeId())) {
                throw LeaveValidation.validationError(
                        "You cannot delegate approval to yourself");
            }
            LocalDate today = workingDayService.tenantToday(tenantId);
            if (request.endDate().isBefore(today)) {
                throw LeaveValidation.validationError(
                        "The delegation end date cannot be in the past");
            }
            Employee delegate = employeeRepository.findActiveById(request.delegateEmployeeId())
                    .orElseThrow(() -> LeaveValidation.notFound("Delegate employee"));
            if (delegate.getTenantUserId() == null
                    && findTenantUserId(tenantId, delegate) == null) {
                throw LeaveValidation.validationError(
                        "The delegate must have an active login with leave approval permission");
            }
            if (!employeeHoldsPermission(
                    tenantId, delegate.getEmployeeId(), PERMISSION)) {
                throw LeaveValidation.validationError(
                        "The delegate must have an active login with leave approval permission");
            }
            if (repository.findVisibleTo(delegator.getEmployeeId()).stream()
                    .anyMatch(existing -> existing.isActive()
                            && existing.getDelegateEmployeeId()
                                    .equals(delegate.getEmployeeId())
                            && !existing.getStartDate().isAfter(request.endDate())
                            && !existing.getEndDate().isBefore(request.startDate()))) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DELEGATION_OVERLAP",
                        "An overlapping active delegation already exists for this delegate");
            }
            LeaveApprovalDelegation delegation = repository.saveAndFlush(
                    new LeaveApprovalDelegation(
                            tenantId,
                            delegator.getEmployeeId(),
                            delegate.getEmployeeId(),
                            PERMISSION,
                            request.startDate(),
                            request.endDate(),
                            reason,
                            actorId));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("delegationId", delegation.getDelegationId().toString());
            metadata.put("delegatorEmployeeId", delegator.getEmployeeId().toString());
            metadata.put("delegateEmployeeId", delegate.getEmployeeId().toString());
            metadata.put("startDate", delegation.getStartDate().toString());
            metadata.put("endDate", delegation.getEndDate().toString());
            auditService.record("DELEGATION_CREATED", "LEAVE_DELEGATION",
                    delegation.getDelegationId(), metadata);
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("delegatorName", employeeName(delegator));
            placeholders.put("delegateName", employeeName(delegate));
            placeholders.put("startDate", delegation.getStartDate().toString());
            placeholders.put("endDate", delegation.getEndDate().toString());
            Set<UUID> recipients = new LinkedHashSet<>();
            recipients.add(principal.userId());
            UUID delegateUserId = findTenantUserId(tenantId, delegate);
            if (delegateUserId != null) {
                recipients.add(delegateUserId);
            }
            workflowNotifier.notifyUsersInTenant(tenantId, recipients,
                    "DELEGATION_CREATED", "LEAVE_DELEGATION",
                    delegation.getDelegationId(), "/leave/approvals", placeholders);
            return toResponse(delegation);
        });
    }

    public LeaveDelegationResponse revoke(UUID delegationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = requireEmployee(principal);
            LeaveApprovalDelegation delegation = repository.findById(delegationId)
                    .filter(existing -> !existing.isDeleted())
                    .orElseThrow(() -> LeaveValidation.notFound("Leave delegation"));
            if (!delegation.getDelegatorEmployeeId().equals(self.getEmployeeId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "Only the delegator can revoke this delegation");
            }
            if (!delegation.isActive()) {
                return toResponse(delegation);
            }
            delegation.revoke(actorId);
            LeaveApprovalDelegation saved = repository.saveAndFlush(delegation);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("delegationId", saved.getDelegationId().toString());
            metadata.put("delegatorEmployeeId", saved.getDelegatorEmployeeId().toString());
            metadata.put("delegateEmployeeId", saved.getDelegateEmployeeId().toString());
            auditService.record("DELEGATION_REVOKED", "LEAVE_DELEGATION",
                    saved.getDelegationId(), metadata);
            Employee delegator = employeeRepository.findActiveById(saved.getDelegatorEmployeeId())
                    .orElse(null);
            Employee delegate = employeeRepository.findActiveById(saved.getDelegateEmployeeId())
                    .orElse(null);
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("delegatorName",
                    delegator == null ? "Delegator" : employeeName(delegator));
            placeholders.put("delegateName",
                    delegate == null ? "Delegate" : employeeName(delegate));
            placeholders.put("startDate", saved.getStartDate().toString());
            placeholders.put("endDate", saved.getEndDate().toString());
            Set<UUID> recipients = new LinkedHashSet<>();
            recipients.add(principal.userId());
            if (delegate != null) {
                UUID delegateUserId = findTenantUserId(tenantId, delegate);
                if (delegateUserId != null) {
                    recipients.add(delegateUserId);
                }
            }
            workflowNotifier.notifyUsersInTenant(tenantId, recipients,
                    "DELEGATION_REVOKED", "LEAVE_DELEGATION",
                    saved.getDelegationId(), "/leave/approvals", placeholders);
            return toResponse(saved);
        });
    }

    /** True when the caller has any active delegation as the delegate today. */
    public boolean isActiveDelegate(AuthenticatedUser principal) {
        if (principal == null) {
            return false;
        }
        Employee self = findSelf(principal);
        if (self == null) {
            return false;
        }
        LocalDate today = workingDayService.tenantToday(self.getTenantId());
        return !repository.findActiveForDelegate(self.getEmployeeId(), today).isEmpty();
    }

    public List<LeaveApprovalDelegation> activeForDelegate(
            UUID delegateEmployeeId, LocalDate onDate) {
        return repository.findActiveForDelegate(delegateEmployeeId, onDate);
    }

    /**
     * Returns the delegator employee id when the actor is an active delegate of
     * the natural approver for this stage, otherwise null.
     */
    public UUID delegatorForStage(
            LeaveApprovalStage stage,
            Employee employee,
            UUID actorEmployeeId,
            LocalDate onDate) {
        if (stage == null || employee == null || actorEmployeeId == null) {
            return null;
        }
        for (LeaveApprovalDelegation delegation :
                repository.findActiveForDelegate(actorEmployeeId, onDate)) {
            if (PERMISSION.equals(delegation.getPermission())
                    && delegatorMatchesStage(
                            stage, employee, delegation.getDelegatorEmployeeId(),
                            employee.getTenantId())) {
                return delegation.getDelegatorEmployeeId();
            }
        }
        return null;
    }

    /**
     * Employee ids whose requests the delegate may see because an active
     * delegation lets them act for the delegator (reporting chain and led teams).
     */
    public Set<UUID> delegatedEmployeeIds(
            UUID delegateEmployeeId, UUID tenantId, LocalDate onDate) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (LeaveApprovalDelegation delegation :
                repository.findActiveForDelegate(delegateEmployeeId, onDate)) {
            UUID delegatorId = delegation.getDelegatorEmployeeId();
            collectReports(delegatorId, ids, 0);
            ids.addAll(teamLeadLookup.ledMemberIds(tenantId, delegatorId));
        }
        return ids;
    }

    private boolean delegatorMatchesStage(
            LeaveApprovalStage stage,
            Employee target,
            UUID delegatorEmployeeId,
            UUID tenantId) {
        return switch (stage.getApproverType()) {
            case LeaveApprovalStage.APPROVER_MANAGER ->
                    delegatorEmployeeId.equals(target.getReportingManagerId());
            case LeaveApprovalStage.APPROVER_SKIP_LEVEL -> {
                UUID managerId = target.getReportingManagerId();
                UUID skipLevel = managerId == null ? null
                        : employeeRepository.findActiveById(managerId)
                                .map(Employee::getReportingManagerId)
                                .orElse(null);
                yield delegatorEmployeeId.equals(skipLevel);
            }
            case LeaveApprovalStage.APPROVER_TEAM_LEAD ->
                    teamLeadLookup.isLeadOf(
                            tenantId, delegatorEmployeeId, target.getEmployeeId());
            case LeaveApprovalStage.APPROVER_HR ->
                    employeeHoldsPermission(
                            tenantId, delegatorEmployeeId, "LEAVE_REQUEST_OVERRIDE");
            case LeaveApprovalStage.APPROVER_DESIGNATION -> {
                String designationId = stage.getApproverConfig() == null
                        ? null
                        : stage.getApproverConfig().path("designationId").asString(null);
                yield designationId != null
                        && designationId.equals(String.valueOf(
                                employeeRepository.findActiveById(delegatorEmployeeId)
                                        .map(Employee::getDesignationId)
                                        .orElse(null)));
            }
            case LeaveApprovalStage.APPROVER_USER_GROUP -> {
                var config = stage.getApproverConfig();
                if (config == null) {
                    yield false;
                }
                boolean byEmployee = false;
                if (config.has("employeeIds")) {
                    for (var node : config.get("employeeIds")) {
                        if (delegatorEmployeeId.toString().equals(node.asString())) {
                            byEmployee = true;
                            break;
                        }
                    }
                }
                boolean byRole = false;
                if (!byEmployee && config.has("roles")) {
                    for (var node : config.get("roles")) {
                        if (delegatorHoldsRole(
                                tenantId, delegatorEmployeeId, node.asString())) {
                            byRole = true;
                            break;
                        }
                    }
                }
                yield byEmployee || byRole;
            }
            default -> false;
        };
    }

    private boolean employeeHoldsPermission(
            UUID tenantId, UUID employeeId, String permission) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                JOIN polar_tenant.tenant_users u
                  ON u.tenant_id = e.tenant_id
                 AND u.is_deleted = FALSE AND u.is_active = TRUE
                 AND (u.tenant_user_id = e.tenant_user_id
                      OR (e.tenant_user_id IS NULL
                          AND lower(u.email) = lower(e.official_email)))
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = e.tenant_id
                 AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_role_permissions rp
                  ON rp.role_id = a.role_id
                 AND rp.is_deleted = FALSE AND rp.is_active = TRUE
                JOIN polar_iam.iam_permissions p
                  ON p.permission_id = rp.permission_id
                 AND p.is_deleted = FALSE AND p.is_active = TRUE
                WHERE e.tenant_id = ? AND e.employee_id = ?
                  AND e.is_deleted = FALSE AND e.is_active = TRUE
                  AND p.code = ?
                """, Integer.class, tenantId, employeeId, permission);
        return count != null && count > 0;
    }

    private UUID findTenantUserId(UUID tenantId, Employee employee) {
        if (employee.getTenantUserId() != null) {
            return employee.getTenantUserId();
        }
        List<UUID> ids = jdbcTemplate.queryForList("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND is_deleted = FALSE AND is_active = TRUE
                  AND lower(email) = lower(?)
                LIMIT 1
                """, UUID.class, tenantId, employee.getOfficialEmail());
        return ids.isEmpty() ? null : ids.get(0);
    }

    private boolean delegatorHoldsRole(UUID tenantId, UUID employeeId, String roleCode) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                JOIN polar_tenant.tenant_users u
                  ON u.tenant_id = e.tenant_id
                 AND u.is_deleted = FALSE AND u.is_active = TRUE
                 AND (u.tenant_user_id = e.tenant_user_id
                      OR (e.tenant_user_id IS NULL
                          AND lower(u.email) = lower(e.official_email)))
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = e.tenant_id
                 AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_roles r
                  ON r.role_id = a.role_id AND r.is_deleted = FALSE
                WHERE e.tenant_id = ? AND e.employee_id = ?
                  AND e.is_deleted = FALSE AND e.is_active = TRUE
                  AND r.code = ?
                """, Integer.class, tenantId, employeeId, roleCode);
        return count != null && count > 0;
    }

    private void collectReports(UUID managerId, Set<UUID> collected, int depth) {
        if (depth >= MAX_CHAIN_DEPTH) {
            return;
        }
        for (Employee report : employeeRepository.findDirectReports(managerId)) {
            if (collected.add(report.getEmployeeId())) {
                collectReports(report.getEmployeeId(), collected, depth + 1);
            }
        }
    }

    private Employee requireEmployee(AuthenticatedUser principal) {
        Employee self = findSelf(principal);
        if (self == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                    "No employee profile is linked to this account");
        }
        return self;
    }

    private Employee findSelf(AuthenticatedUser principal) {
        if (principal == null || principal.email() == null || principal.email().isBlank()) {
            return null;
        }
        return employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                .orElse(null);
    }

    private LeaveDelegationResponse toResponse(LeaveApprovalDelegation delegation) {
        String delegatorName = employeeRepository.findActiveById(delegation.getDelegatorEmployeeId())
                .map(this::employeeName)
                .orElse("Employee");
        String delegateName = employeeRepository.findActiveById(delegation.getDelegateEmployeeId())
                .map(this::employeeName)
                .orElse("Employee");
        return new LeaveDelegationResponse(
                delegation.getDelegationId(),
                delegation.getDelegatorEmployeeId(),
                delegatorName,
                delegation.getDelegateEmployeeId(),
                delegateName,
                delegation.getPermission(),
                delegation.getStartDate(),
                delegation.getEndDate(),
                delegation.getReason(),
                delegation.isActive(),
                delegation.getCreatedAt());
    }

    private String employeeName(Employee employee) {
        return (employee.getFirstName() + " " + employee.getLastName()).trim();
    }
}
