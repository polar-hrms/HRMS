package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.ClearanceItemRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.ClearanceItemResponse;
import com.polar.hrms.emp.dto.EmpProfileDtos.ExitRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.ExitResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeExitClearanceItem;
import com.polar.hrms.emp.entity.EmployeeExitProcess;
import com.polar.hrms.emp.entity.EmployeeLifecycleEvent;
import com.polar.hrms.emp.repository.EmployeeExitClearanceItemRepository;
import com.polar.hrms.emp.repository.EmployeeExitProcessRepository;
import com.polar.hrms.emp.repository.EmployeeLifecycleEventRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.service.OrgChartRefresher;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class EmployeeExitService {

    private static final Set<String> EXIT_TYPES =
            Set.of("RESIGNATION", "TERMINATION", "RETIREMENT", "DEATH", "ABSCONDING");
    private static final List<DefaultClearanceItem> DEFAULT_CLEARANCE = List.of(
            new DefaultClearanceItem("IT", "Return laptop and IT assets"),
            new DefaultClearanceItem("IT", "Disable email and system access"),
            new DefaultClearanceItem("ASSET", "Return ID card and access badge"),
            new DefaultClearanceItem("FINANCE", "Clear advances and expense claims"),
            new DefaultClearanceItem("HR", "Complete exit interview and handover"),
            new DefaultClearanceItem("ACCESS", "Revoke building and visitor access"));

    private final EmployeeExitProcessRepository exitRepository;
    private final EmployeeExitClearanceItemRepository clearanceRepository;
    private final EmployeeLifecycleEventRepository lifecycleRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final OrgChartRefresher orgChartRefresher;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    @Autowired
    private WorkflowNotifier workflowNotifier;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private com.polar.hrms.shift.service.ShiftAssignmentService shiftAssignmentService;
    @Autowired
    private com.polar.hrms.shift.service.ShiftRotationService shiftRotationService;

    public EmployeeExitService(EmployeeExitProcessRepository exitRepository,
                               EmployeeExitClearanceItemRepository clearanceRepository,
                               EmployeeLifecycleEventRepository lifecycleRepository,
                               EmployeeRepository employeeRepository,
                               EmployeeAccessGuard accessGuard,
                               OrgChartRefresher orgChartRefresher,
                               TenantAwareTransactionCallback transactionCallback,
                               AuditActor auditActor,
                               AuditService auditService) {
        this.exitRepository = exitRepository;
        this.clearanceRepository = clearanceRepository;
        this.lifecycleRepository = lifecycleRepository;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.orgChartRefresher = orgChartRefresher;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public ExitResponse get(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            EmployeeExitProcess process = exitRepository.findOpenByEmployee(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Exit process"));
            return toResponse(process);
        });
    }

    public ExitResponse initiate(UUID employeeId, ExitRequest request,
                                 AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String exitType = normalizeExitType(request.exitType());
        if (request.lastWorkingDay().isBefore(request.resignationDate())) {
            throw OrgValidation.validationError(
                    "Last working day cannot be before the resignation date");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadReadable(employeeId, principal);
            exitRepository.findOpenByEmployee(employeeId).ifPresent(existing -> {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "EXIT_ALREADY_INITIATED",
                        "An exit process is already open for this employee");
            });
            if (Employee.STATUS_TERMINATED.equals(employee.getEmploymentStatus())) {
                throw OrgValidation.validationError(
                        "A terminated employee cannot start a new exit process");
            }
            EmployeeExitProcess process = new EmployeeExitProcess(tenantId, employeeId,
                    request.resignationDate(), request.lastWorkingDay(), exitType,
                    request.noticePeriodDays(), trimToNull(request.exitInterviewNotes()),
                    actorId);
            exitRepository.saveAndFlush(process);

            List<String> items = request.clearanceItems() == null
                    || request.clearanceItems().isEmpty()
                    ? DEFAULT_CLEARANCE.stream().map(DefaultClearanceItem::itemName).toList()
                    : request.clearanceItems();
            if (request.clearanceItems() == null || request.clearanceItems().isEmpty()) {
                for (DefaultClearanceItem item : DEFAULT_CLEARANCE) {
                    clearanceRepository.save(new EmployeeExitClearanceItem(
                            tenantId, process.getExitProcessId(), item.category(),
                            item.itemName(), actorId));
                }
            } else {
                for (String item : items) {
                    clearanceRepository.save(new EmployeeExitClearanceItem(
                            tenantId, process.getExitProcessId(), "HR",
                            item.trim(), actorId));
                }
            }
            clearanceRepository.flush();

            if (Employee.STATUS_ACTIVE.equals(employee.getEmploymentStatus())) {
                employee.changeEmploymentStatus(Employee.STATUS_ON_NOTICE, actorId);
                employeeRepository.saveAndFlush(employee);
                orgChartRefresher.refresh();
            }

            lifecycleRepository.saveAndFlush(new EmployeeLifecycleEvent(tenantId, employeeId,
                    "SEPARATION", request.lastWorkingDay(), null,
                    Map.of("exitType", exitType,
                            "lastWorkingDay", request.lastWorkingDay().toString()),
                    actorId, null, null, "Exit process initiated"));
            auditService.record("EMPLOYEE_EXIT_INITIATED", "EMPLOYEE_EXIT",
                    process.getExitProcessId(),
                    Map.of("employeeId", employeeId.toString(), "exitType", exitType));
            // WF-EMP-006: exit initiation is visible to employee, manager and HR.
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "EMPLOYEE_EXIT_INITIATED", "EMPLOYEE_EXIT", process.getExitProcessId(),
                    "/employees", Map.of("employeeName", fullName(employee),
                            "lastWorkingDay", process.getLastWorkingDay().toString()));
            return toResponse(process);
        });
    }

    /**
     * WF-EMP-001: completes an exit process once every clearance item is
     * cleared or waived. Sets final settlement to COMPLETED, moves the employee
     * to TERMINATED, removes login access, and notifies the employee, manager
     * and HR. Idempotent for an employee already TERMINATED.
     */
    public ExitResponse complete(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadReadable(employeeId, principal);
            EmployeeExitProcess process = exitRepository.findOpenByEmployee(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Exit process"));
            if (!EmployeeExitProcess.CLEARANCE_COMPLETE.equals(process.getClearanceStatus())) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "EXIT_CLEARANCE_INCOMPLETE",
                        "All clearance items must be cleared or waived before completing the exit");
            }
            process.changeSettlementStatus("COMPLETED", actorId);
            exitRepository.saveAndFlush(process);

            if (!Employee.STATUS_TERMINATED.equals(employee.getEmploymentStatus())) {
                employee.changeEmploymentStatus(Employee.STATUS_TERMINATED, actorId);
            }
            UUID tenantUserId = employee.getTenantUserId();
            if (tenantUserId != null) {
                entityManager.createNativeQuery("""
                        UPDATE polar_tenant.tenant_users
                           SET is_active = FALSE, is_deleted = TRUE, status = 0,
                               deleted_by = ?3, deleted_at = CURRENT_TIMESTAMP,
                               updated_by = ?3, updated_at = CURRENT_TIMESTAMP,
                               row_version = row_version + 1
                         WHERE tenant_id = ?1 AND tenant_user_id = ?2
                        """)
                        .setParameter(1, tenantId)
                        .setParameter(2, tenantUserId)
                        .setParameter(3, actorId)
                        .executeUpdate();
                entityManager.createNativeQuery("""
                        UPDATE polar_auth.auth_refresh_tokens
                           SET revoked_at = CURRENT_TIMESTAMP
                         WHERE tenant_id = ?1 AND tenant_user_id = ?2
                           AND revoked_at IS NULL
                        """)
                        .setParameter(1, tenantId)
                        .setParameter(2, tenantUserId)
                        .executeUpdate();
                employee.clearTenantUser(actorId);
            }
            employeeRepository.saveAndFlush(employee);
            orgChartRefresher.refresh();
            // GAP-M7-03: exit completion ends active and future shift plans on
            // the last working day in the same transaction.
            shiftAssignmentService.endAllForEmployee(
                    employeeId, process.getLastWorkingDay(),
                    "EMPLOYEE_TERMINATED", actorId);
            shiftRotationService.endAllForEmployee(
                    employeeId, process.getLastWorkingDay(),
                    "EMPLOYEE_TERMINATED", actorId);

            auditService.record("EMPLOYEE_EXIT_COMPLETED", "EMPLOYEE_EXIT",
                    process.getExitProcessId(),
                    Map.of("employeeId", employeeId.toString(),
                            "lastWorkingDay", process.getLastWorkingDay().toString()));
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "EMPLOYEE_EXIT_COMPLETED", "EMPLOYEE_EXIT", process.getExitProcessId(),
                    "/employees", Map.of("employeeName", fullName(employee)));
            return toResponse(process);
        });
    }

    public List<ClearanceItemResponse> clearance(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            EmployeeExitProcess process = exitRepository.findOpenByEmployee(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Exit process"));
            return clearanceRepository.findForProcess(process.getExitProcessId()).stream()
                    .map(this::toResponse).toList();
        });
    }

    public ClearanceItemResponse updateClearanceItem(UUID employeeId, UUID clearanceItemId,
                                                     ClearanceItemRequest request,
                                                     AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String status = request.status() == null
                ? "" : request.status().trim().toUpperCase(Locale.ROOT);
        if (!EmployeeExitClearanceItem.CLEARED.equals(status)
                && !EmployeeExitClearanceItem.WAIVED.equals(status)
                && !EmployeeExitClearanceItem.PENDING.equals(status)) {
            throw OrgValidation.validationError(
                    "Clearance status must be PENDING, CLEARED or WAIVED");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadReadable(employeeId, principal);
            EmployeeExitProcess process = exitRepository.findOpenByEmployee(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Exit process"));
            EmployeeExitClearanceItem item = clearanceRepository
                    .findActiveById(clearanceItemId)
                    .filter(found -> found.getExitProcessId()
                            .equals(process.getExitProcessId()))
                    .orElseThrow(() -> OrgValidation.notFound("Clearance item"));
            if (EmployeeExitClearanceItem.PENDING.equals(status)) {
                item.reopen(actorId);
            } else {
                item.clear(status, trimToNull(request.remarks()), actorId);
            }
            clearanceRepository.saveAndFlush(item);
            recalculateClearanceStatus(process, actorId);
            auditService.record("EMPLOYEE_EXIT_CLEARANCE_UPDATED", "EMPLOYEE_EXIT_CLEARANCE",
                    item.getClearanceItemId(),
                    Map.of("employeeId", employee.getEmployeeId().toString(),
                            "status", status));
            return toResponse(item);
        });
    }

    private void recalculateClearanceStatus(EmployeeExitProcess process, UUID actorId) {
        long pending = clearanceRepository.countPending(process.getExitProcessId());
        String status = pending == 0
                ? EmployeeExitProcess.CLEARANCE_COMPLETE
                : EmployeeExitProcess.CLEARANCE_IN_PROGRESS;
        if (!status.equals(process.getClearanceStatus())) {
            process.changeClearanceStatus(status, actorId);
            exitRepository.saveAndFlush(process);
        }
    }

    private Employee loadReadable(UUID employeeId, AuthenticatedUser principal) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
        accessGuard.requireReadable(employee, principal);
        return employee;
    }

    private ExitResponse toResponse(EmployeeExitProcess process) {
        List<EmployeeExitClearanceItem> items =
                clearanceRepository.findForProcess(process.getExitProcessId());
        long pending = items.stream()
                .filter(item -> EmployeeExitClearanceItem.PENDING.equals(item.getStatus()))
                .count();
        return new ExitResponse(
                process.getExitProcessId(),
                process.getEmployeeId(),
                process.getResignationDate(),
                process.getLastWorkingDay(),
                process.getExitType(),
                process.getNoticePeriodDays(),
                process.getClearanceStatus(),
                process.getFinalSettlementStatus(),
                process.getExitInterviewNotes(),
                pending,
                items.stream().map(this::toResponse).toList(),
                process.getCreatedAt(),
                process.getUpdatedAt());
    }

    private ClearanceItemResponse toResponse(EmployeeExitClearanceItem item) {
        return new ClearanceItemResponse(
                item.getClearanceItemId(),
                item.getCategory(),
                item.getItemName(),
                item.getStatus(),
                item.getClearedBy(),
                item.getClearedAt(),
                item.getRemarks());
    }

    private String normalizeExitType(String value) {
        String type = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!EXIT_TYPES.contains(type)) {
            throw OrgValidation.validationError("Unknown exit type");
        }
        return type;
    }

    private String fullName(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getLastName() != null && !employee.getLastName().isBlank()) {
            name.append(' ').append(employee.getLastName());
        }
        return name.toString().trim();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record DefaultClearanceItem(String category, String itemName) {
    }
}
