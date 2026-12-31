package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.OvertimeEntryResponse;
import com.polar.hrms.att.dto.OvertimePolicyRequest;
import com.polar.hrms.att.dto.OvertimePolicyResponse;
import com.polar.hrms.att.dto.OvertimeReviewRequest;
import com.polar.hrms.att.entity.OvertimeEntry;
import com.polar.hrms.att.entity.OvertimePolicy;
import com.polar.hrms.att.repository.OvertimeEntryRepository;
import com.polar.hrms.att.repository.OvertimePolicyRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class OvertimeService {

    private final OvertimePolicyRepository policyRepository;
    private final OvertimeEntryRepository entryRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final AttendanceAccessGuard accessGuard;
    private final WorkflowNotifier workflowNotifier;

    public OvertimeService(
            OvertimePolicyRepository policyRepository,
            OvertimeEntryRepository entryRepository,
            EmployeeRepository employeeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            AttendanceAccessGuard accessGuard,
            WorkflowNotifier workflowNotifier) {
        this.policyRepository = policyRepository;
        this.entryRepository = entryRepository;
        this.employeeRepository = employeeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.accessGuard = accessGuard;
        this.workflowNotifier = workflowNotifier;
    }

    public OvertimePolicyResponse currentPolicy(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> toResponse(
                policyRepository.findActiveByTenantId(tenantId)
                        .orElseGet(() -> policyRepository.saveAndFlush(
                                new OvertimePolicy(
                                        tenantId, OvertimePolicy.DEFAULT_NAME, actorId)))));
    }

    public OvertimePolicyResponse updatePolicy(
            OvertimePolicyRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validate(request);
        return transactionCallback.executeInTenant(tenantId, () -> {
            OvertimePolicy policy = policyRepository.findActiveByTenantId(tenantId)
                    .orElseGet(() -> policyRepository.saveAndFlush(
                            new OvertimePolicy(
                                    tenantId, OvertimePolicy.DEFAULT_NAME, actorId)));
            policy.update(
                    request.policyName().trim(),
                    request.eligibilityEmploymentTypeIds(),
                    request.dailyCapMinutes(),
                    request.weeklyCapMinutes(),
                    request.monthlyCapMinutes(),
                    request.minimumOtMinutes(),
                    request.weekdayMultiplier(),
                    request.weekendMultiplier(),
                    request.holidayMultiplier(),
                    request.approvalRequired() == null || request.approvalRequired(),
                    request.effectiveFrom(),
                    actorId);
            OvertimePolicy saved = policyRepository.saveAndFlush(policy);
            auditService.record("OVERTIME_POLICY_UPDATED", "OVERTIME_POLICY",
                    saved.getOvertimePolicyId(),
                    Map.of("dailyCapMinutes", saved.getDailyCapMinutes()));
            return toResponse(saved);
        });
    }

    public List<OvertimeEntryResponse> list(
            UUID employeeId,
            LocalDate from,
            LocalDate to,
            String status,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        if (from != null && to != null && from.isAfter(to)) {
            throw AttendanceValidation.validationError(
                    "The from date must be on or before the to date");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<OvertimeEntry> entries = entryRepository.search(
                    employeeId, from, to, normalizeStatus(status));
            Map<UUID, Employee> employees = employees(entries);
            return entries.stream()
                    .map(entry -> toResponse(entry, employees.get(entry.getEmployeeId())))
                    .toList();
        });
    }

    public OvertimeEntryResponse approve(
            UUID entryId, OvertimeReviewRequest request, AuthenticatedUser principal) {
        return review(entryId, request, principal, true);
    }

    public OvertimeEntryResponse reject(
            UUID entryId, OvertimeReviewRequest request, AuthenticatedUser principal) {
        return review(entryId, request, principal, false);
    }

    private OvertimeEntryResponse review(
            UUID entryId,
            OvertimeReviewRequest request,
            AuthenticatedUser principal,
            boolean approve) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = request == null || request.remarks() == null
                ? null : request.remarks().trim();
        return transactionCallback.executeInTenant(tenantId, () -> {
            OvertimeEntry entry = entryRepository.findActiveByIdForUpdate(entryId)
                    .orElseThrow(() -> AttendanceValidation.notFound("Overtime entry"));
            Employee target = employeeRepository.findActiveById(entry.getEmployeeId())
                    .orElse(null);
            accessGuard.requireOvertimeReview(target, principal);
            if (!OvertimeEntry.STATUS_PENDING.equals(entry.getApprovalStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "OVERTIME_NOT_PENDING",
                        "Only pending overtime entries can be reviewed");
            }
            if (approve) {
                entry.approve(actorId, actorId);
            } else {
                entry.reject(actorId, remarks, actorId);
            }
            OvertimeEntry saved = entryRepository.saveAndFlush(entry);
            auditService.record(
                    approve ? "OVERTIME_APPROVED" : "OVERTIME_REJECTED",
                    "OVERTIME_ENTRY",
                    saved.getOvertimeEntryId(),
                    Map.of(
                            "employeeId", saved.getEmployeeId(),
                            "otMinutes", saved.getOtMinutes()));
            Employee employee = employeeRepository.findActiveById(saved.getEmployeeId())
                    .orElse(null);
            String employeeName = employeeName(employee);
            workflowNotifier.notifyEmployee(
                    tenantId,
                    saved.getEmployeeId(),
                    approve ? "OVERTIME_APPROVED" : "OVERTIME_REJECTED",
                    "OVERTIME_ENTRY",
                    saved.getOvertimeEntryId(),
                    "/attendance/overtime",
                    Map.of(
                            "employeeName", employeeName == null ? "" : employeeName,
                            "date", saved.getAttendanceDate().toString(),
                            "otMinutes", String.valueOf(saved.getOtMinutes()),
                            "reason", remarks == null ? "" : remarks));
            return toResponse(saved, employee);
        });
    }

    /**
     * Creates or updates the tenant default. Called by tenant provisioning and
     * the first read; no transaction is opened because callers already hold one.
     */
    public OvertimePolicy ensureDefault(UUID tenantId, UUID actorId) {
        return policyRepository.findActiveByTenantId(tenantId)
                .orElseGet(() -> policyRepository.saveAndFlush(
                        new OvertimePolicy(tenantId, OvertimePolicy.DEFAULT_NAME, actorId)));
    }

    private void validate(OvertimePolicyRequest request) {
        if (request.weeklyCapMinutes() < request.dailyCapMinutes()) {
            throw AttendanceValidation.validationError(
                    "Weekly overtime cap must be at least the daily cap");
        }
        if (request.monthlyCapMinutes() < request.weeklyCapMinutes()) {
            throw AttendanceValidation.validationError(
                    "Monthly overtime cap must be at least the weekly cap");
        }
        if (request.minimumOtMinutes() > request.dailyCapMinutes()) {
            throw AttendanceValidation.validationError(
                    "Minimum overtime minutes cannot exceed the daily cap");
        }
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase();
        if (!Set.of(
                OvertimeEntry.STATUS_PENDING,
                OvertimeEntry.STATUS_APPROVED,
                OvertimeEntry.STATUS_REJECTED).contains(normalized)) {
            throw AttendanceValidation.validationError("Unknown overtime status");
        }
        return normalized;
    }

    private Map<UUID, Employee> employees(List<OvertimeEntry> entries) {
        Set<UUID> ids = new HashSet<>();
        for (OvertimeEntry entry : entries) {
            ids.add(entry.getEmployeeId());
        }
        Map<UUID, Employee> employees = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Employee employee : employeeRepository.findActiveByIds(ids)) {
                employees.put(employee.getEmployeeId(), employee);
            }
        }
        return employees;
    }

    private OvertimePolicyResponse toResponse(OvertimePolicy policy) {
        return new OvertimePolicyResponse(
                policy.getOvertimePolicyId(),
                policy.getPolicyName(),
                policy.getEligibilityEmploymentTypeIds(),
                policy.getDailyCapMinutes(),
                policy.getWeeklyCapMinutes(),
                policy.getMonthlyCapMinutes(),
                policy.getMinimumOtMinutes(),
                policy.getWeekdayMultiplier(),
                policy.getWeekendMultiplier(),
                policy.getHolidayMultiplier(),
                policy.isApprovalRequired(),
                policy.getEffectiveFrom(),
                policy.isActive(),
                policy.getCreatedAt(),
                policy.getUpdatedAt());
    }

    private OvertimeEntryResponse toResponse(OvertimeEntry entry, Employee employee) {
        return new OvertimeEntryResponse(
                entry.getOvertimeEntryId(),
                entry.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                entry.getAttendanceDate(),
                entry.getOtMinutes(),
                entry.getOtType(),
                entry.getMultiplier(),
                entry.getApprovalStatus(),
                entry.getApprovedBy(),
                entry.getApprovedAt(),
                entry.getRejectionReason(),
                entry.getCalculatedAt());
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
