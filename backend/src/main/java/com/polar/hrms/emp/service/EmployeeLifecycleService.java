package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.LifecycleEventRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.LifecycleEventResponse;
import com.polar.hrms.emp.dto.EmpProfileDtos.ProbationReviewRequest;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeLifecycleEvent;
import com.polar.hrms.emp.repository.EmployeeLifecycleEventRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.org.entity.EmploymentType;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.service.OrgChartRefresher;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class EmployeeLifecycleService {

    private static final Set<String> EVENT_TYPES = Set.of(
            "PROBATION_START", "PROBATION_END", "CONFIRMATION", "TRANSFER", "PROMOTION",
            "DEMOTION", "SEPARATION", "REHIRE", "CONTRACT_RENEWAL");

    private static final int MAX_CHAIN_DEPTH = 50;

    private final EmployeeLifecycleEventRepository lifecycleRepository;
    private final EmployeeRepository employeeRepository;
    private final EmploymentTypeRepository employmentTypeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final WorkLocationRepository workLocationRepository;
    private final EmployeeHistoryRecorder historyRecorder;
    private final OrgChartRefresher orgChartRefresher;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService;

    @Autowired
    private WorkflowNotifier workflowNotifier;

    public EmployeeLifecycleService(EmployeeLifecycleEventRepository lifecycleRepository,
                                    EmployeeRepository employeeRepository,
                                    EmploymentTypeRepository employmentTypeRepository,
                                    DepartmentRepository departmentRepository,
                                    DesignationRepository designationRepository,
                                    WorkLocationRepository workLocationRepository,
                                    EmployeeHistoryRecorder historyRecorder,
                                    OrgChartRefresher orgChartRefresher,
                                    EmployeeAccessGuard accessGuard,
                                    TenantAwareTransactionCallback transactionCallback,
                                    AuditActor auditActor,
                                    AuditService auditService,
                                    com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService) {
        this.lifecycleRepository = lifecycleRepository;
        this.employeeRepository = employeeRepository;
        this.employmentTypeRepository = employmentTypeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.workLocationRepository = workLocationRepository;
        this.historyRecorder = historyRecorder;
        this.orgChartRefresher = orgChartRefresher;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.subscriptionService = subscriptionService;
    }

    public List<LifecycleEventResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            return lifecycleRepository.findForEmployee(employeeId).stream()
                    .map(this::toResponse).toList();
        });
    }

    public LifecycleEventResponse record(UUID employeeId, LifecycleEventRequest request,
                                         AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String eventType = normalizeType(request.eventType());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadReadable(employeeId, principal);
            if (lifecycleRepository.existsForEmployeeOn(
                    employeeId, eventType, request.effectiveDate())) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "LIFECYCLE_EVENT_ALREADY_RECORDED",
                        "This lifecycle event is already recorded for that date");
            }
            EmployeeLifecycleEvent event = new EmployeeLifecycleEvent(tenantId, employeeId,
                    eventType, request.effectiveDate(), request.oldValues(),
                    request.newValues(), auditActor.requireActorId(), request.approvedBy(),
                    request.workflowInstanceId(),
                    request.remarks() == null ? null : request.remarks().trim());
            lifecycleRepository.saveAndFlush(event);
            // WF-EMP-002: transfer, promotion, demotion and rehire events now
            // update the employee master data instead of being log-only.
            List<String> appliedEffects = applyEffects(employee, eventType,
                    request.newValues(), actorId);
            Map<String, Object> auditMetadata = new LinkedHashMap<>();
            auditMetadata.put("employeeId", employeeId.toString());
            auditMetadata.put("eventType", eventType);
            if (!appliedEffects.isEmpty()) {
                auditMetadata.put("appliedEffects", appliedEffects);
            }
            auditService.record("EMPLOYEE_LIFECYCLE_EVENT_RECORDED",
                    "EMPLOYEE_LIFECYCLE_EVENT", event.getLifecycleEventId(),
                    auditMetadata);
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "EMPLOYEE_LIFECYCLE_RECORDED", "EMPLOYEE_LIFECYCLE_EVENT",
                    event.getLifecycleEventId(), "/employees",
                    Map.of(
                            "employeeName", fullName(employee),
                            "eventType", eventType,
                            "eventDate", request.effectiveDate().toString()));
            return toResponse(event);
        });
    }

    public LifecycleEventResponse probationReview(UUID employeeId,
                                                  ProbationReviewRequest request,
                                                  AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadReadable(employeeId, principal);
            LocalDate effectiveDate = request.effectiveDate() == null
                    ? LocalDate.now() : request.effectiveDate();
            Map<String, Object> newValues = new LinkedHashMap<>();
            newValues.put("event", "CONFIRMATION");
            newValues.put("employmentStatus", employee.getEmploymentStatus());
            newValues.put("dateOfJoining", employee.getDateOfJoining().toString());
            LocalDate storedEnd = employee.getProbationEndDate() != null
                    ? employee.getProbationEndDate()
                    : probationEndDate(employee).orElse(null);
            if (storedEnd != null) {
                newValues.put("probationEndDate", storedEnd.toString());
                if (employee.getProbationEndDate() == null) {
                    employee.scheduleProbationEnd(storedEnd, actorId);
                }
            }
            newValues.put("confirmationDate", effectiveDate.toString());
            employee.confirmProbation(effectiveDate, actorId);
            employeeRepository.saveAndFlush(employee);
            EmployeeLifecycleEvent event = new EmployeeLifecycleEvent(tenantId, employeeId,
                    EmployeeLifecycleEvent.CONFIRMATION, effectiveDate, null, newValues,
                    actorId, null, null,
                    request.remarks() == null ? null : request.remarks().trim());
            lifecycleRepository.saveAndFlush(event);
            auditService.record("EMPLOYEE_PROBATION_REVIEWED",
                    "EMPLOYEE_LIFECYCLE_EVENT", event.getLifecycleEventId(),
                    Map.of("employeeId", employeeId.toString(),
                            "effectiveDate", effectiveDate.toString(),
                            "confirmationDate", effectiveDate.toString()));
            return toResponse(event);
        });
    }

    /**
     * Applies the employee record changes implied by a lifecycle event. The
     * changed field names are returned for the audit metadata.
     */
    private List<String> applyEffects(Employee employee, String eventType,
                                      Map<String, Object> newValues, UUID actorId) {
        if (newValues == null) {
            newValues = Map.of();
        }
        if (newValues.isEmpty() && !"REHIRE".equals(eventType)) {
            return List.of();
        }
        UUID departmentId = employee.getDepartmentId();
        UUID designationId = employee.getDesignationId();
        UUID reportingManagerId = employee.getReportingManagerId();
        UUID workLocationId = employee.getWorkLocationId();
        String employmentStatus = employee.getEmploymentStatus();
        List<String> applied = new ArrayList<>();

        switch (eventType) {
            case "TRANSFER" -> {
                departmentId = overriddenUuid(newValues, "departmentId", departmentId);
                workLocationId = overriddenUuid(newValues, "workLocationId", workLocationId);
                reportingManagerId = overriddenUuid(newValues, "reportingManagerId", reportingManagerId);
            }
            case "PROMOTION", "DEMOTION" -> {
                designationId = overriddenUuid(newValues, "designationId", designationId);
                departmentId = overriddenUuid(newValues, "departmentId", departmentId);
                reportingManagerId = overriddenUuid(newValues, "reportingManagerId", reportingManagerId);
            }
            case "REHIRE" -> {
                if (!Employee.STATUS_TERMINATED.equals(employee.getEmploymentStatus())) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST,
                            "INVALID_STATUS_TRANSITION",
                            "Only a terminated employee can be rehired");
                }
                subscriptionService.requireCapacity(employee.getTenantId(), "MAX_EMPLOYEES");
                employmentStatus = Employee.STATUS_ACTIVE;
                applied.add("employmentStatus");
            }
            default -> {
                return List.of();
            }
        }

        if (!java.util.Objects.equals(departmentId, employee.getDepartmentId())) {
            if (departmentId != null && departmentRepository.findActiveById(departmentId).isEmpty()) {
                throw OrgValidation.validationError("Department does not exist in this tenant");
            }
            applied.add("departmentId");
        }
        if (!java.util.Objects.equals(designationId, employee.getDesignationId())) {
            if (designationId != null && designationRepository.findActiveById(designationId).isEmpty()) {
                throw OrgValidation.validationError("Designation does not exist in this tenant");
            }
            applied.add("designationId");
        }
        if (!java.util.Objects.equals(workLocationId, employee.getWorkLocationId())) {
            if (workLocationId != null && workLocationRepository.findActiveById(workLocationId).isEmpty()) {
                throw OrgValidation.validationError("Work location does not exist in this tenant");
            }
            applied.add("workLocationId");
        }
        if (!java.util.Objects.equals(reportingManagerId, employee.getReportingManagerId())) {
            if (reportingManagerId != null) {
                if (reportingManagerId.equals(employee.getEmployeeId())) {
                    throw OrgValidation.validationError("An employee cannot report to themselves");
                }
                Employee manager = employeeRepository.findActiveById(reportingManagerId)
                        .orElseThrow(() -> OrgValidation.validationError(
                                "Reporting manager does not exist in this tenant"));
                validateManagerChain(employee.getEmployeeId(), manager);
            }
            applied.add("reportingManagerId");
        }

        if (applied.isEmpty()) {
            return applied;
        }
        EmployeeHistoryRecorder.Snapshot before = historyRecorder.snapshot(employee);
        employee.update(
                employee.getEmployeeCode(),
                employee.getFirstName(),
                employee.getMiddleName(),
                employee.getLastName(),
                employee.getDateOfBirth(),
                employee.getGender(),
                employee.getGenderId(),
                employee.getMaritalStatusId(),
                employee.getPersonalEmail(),
                employee.getOfficialEmail(),
                employee.getContactNumber(),
                employee.getDateOfJoining(),
                departmentId,
                designationId,
                reportingManagerId,
                employee.getEmploymentTypeId(),
                workLocationId,
                employee.getQualification(),
                employee.getWorkExperienceYears(),
                employee.getProfilePhotoUrl(),
                actorId);
        if (!java.util.Objects.equals(employmentStatus, employee.getEmploymentStatus())) {
            employee.changeEmploymentStatus(employmentStatus, actorId);
        }
        employeeRepository.saveAndFlush(employee);
        historyRecorder.recordChanges(before, employee, actorId);
        if (applied.contains("departmentId") || applied.contains("designationId")
                || applied.contains("reportingManagerId")) {
            orgChartRefresher.refresh();
        }
        return applied;
    }

    private UUID overriddenUuid(Map<String, Object> newValues, String key, UUID current) {
        if (!newValues.containsKey(key)) {
            return current;
        }
        Object raw = newValues.get(key);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw.toString().trim());
        } catch (IllegalArgumentException exception) {
            throw OrgValidation.validationError(key + " must be a UUID");
        }
    }

    private void validateManagerChain(UUID employeeId, Employee manager) {
        Employee cursor = manager;
        int depth = 0;
        while (cursor != null) {
            if (++depth > MAX_CHAIN_DEPTH) {
                throw OrgValidation.validationError(
                        "Reporting hierarchy exceeds the maximum supported depth");
            }
            if (cursor.getEmployeeId().equals(employeeId)) {
                throw OrgValidation.validationError(
                        "Reporting hierarchy cannot contain a cycle");
            }
            UUID next = cursor.getReportingManagerId();
            cursor = next == null
                    ? null
                    : employeeRepository.findActiveById(next).orElse(null);
        }
    }

    private java.util.Optional<LocalDate> probationEndDate(Employee employee) {
        if (employee.getEmploymentTypeId() == null) {
            return java.util.Optional.empty();
        }
        EmploymentType type = employmentTypeRepository
                .findActiveById(employee.getEmploymentTypeId()).orElse(null);
        if (type == null || type.getProbationPeriodMonths() <= 0) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(
                employee.getDateOfJoining().plusMonths(type.getProbationPeriodMonths()));
    }

    private String fullName(Employee employee) {
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getLastName() != null && !employee.getLastName().isBlank()) {
            name.append(' ').append(employee.getLastName());
        }
        return name.toString().trim();
    }

    private Employee loadReadable(UUID employeeId, AuthenticatedUser principal) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
        accessGuard.requireReadable(employee, principal);
        return employee;
    }

    private LifecycleEventResponse toResponse(EmployeeLifecycleEvent event) {
        return new LifecycleEventResponse(
                event.getLifecycleEventId(),
                event.getEmployeeId(),
                event.getEventType(),
                event.getEffectiveDate(),
                event.getOldValues(),
                event.getNewValues(),
                event.getInitiatedBy(),
                event.getApprovedBy(),
                event.getApprovedAt(),
                event.getWorkflowInstanceId(),
                event.getRemarks(),
                event.getCreatedAt());
    }

    private String normalizeType(String value) {
        String eventType = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!EVENT_TYPES.contains(eventType)) {
            throw OrgValidation.validationError("Unknown lifecycle event type");
        }
        return eventType;
    }
}
