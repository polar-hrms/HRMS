package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.MissingPunchRegularizeRequest;
import com.polar.hrms.att.dto.MissingPunchResponse;
import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import com.polar.hrms.att.entity.MissingPunch;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.repository.MissingPunchRepository;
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
public class MissingPunchService {

    private final MissingPunchRepository missingPunchRepository;
    private final AttendanceRegularizationRequestRepository regularizationRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public MissingPunchService(
            MissingPunchRepository missingPunchRepository,
            AttendanceRegularizationRequestRepository regularizationRepository,
            EmployeeRepository employeeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.missingPunchRepository = missingPunchRepository;
        this.regularizationRepository = regularizationRepository;
        this.employeeRepository = employeeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    public List<MissingPunchResponse> list(
            LocalDate from,
            LocalDate to,
            String status,
            UUID employeeId,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        if (from != null && to != null && from.isAfter(to)) {
            throw AttendanceValidation.validationError(
                    "The from date must be on or before the to date");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<MissingPunch> punches = missingPunchRepository.search(
                    from, to, normalizeStatus(status), employeeId);
            Map<UUID, Employee> employees = employees(punches);
            return punches.stream()
                    .map(punch -> toResponse(punch, employees.get(punch.getEmployeeId())))
                    .toList();
        });
    }

    public MissingPunchResponse regularize(
            UUID missingPunchId,
            MissingPunchRegularizeRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            MissingPunch punch = missingPunchRepository.findActiveById(missingPunchId)
                    .orElseThrow(() -> AttendanceValidation.notFound("Missing punch"));
            if (!MissingPunch.STATUS_AUTO_DETECTED.equals(punch.getPunchStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "MISSING_PUNCH_RESOLVED",
                        "This missing punch has already been resolved");
            }
            AttendanceRegularizationRequest regularization = regularizationRepository
                    .findActiveById(request.regularizationRequestId())
                    .orElseThrow(() -> AttendanceValidation.notFound(
                            "Attendance regularization request"));
            if (!regularization.getEmployeeId().equals(punch.getEmployeeId())) {
                throw AttendanceValidation.validationError(
                        "The regularization request belongs to a different employee");
            }
            if (!regularization.getAttendanceDate().equals(punch.getAttendanceDate())) {
                throw AttendanceValidation.validationError(
                        "The regularization request applies to a different date");
            }
            // WF-ATT-004: only an APPROVED regularization for the same employee
            // and date may resolve a missing punch.
            if (!AttendanceRegularizationRequest.STATUS_APPROVED.equals(
                    regularization.getRequestStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "REGULARIZATION_NOT_APPROVED",
                        "Only an approved regularization request can resolve a missing punch");
            }
            punch.regularize(regularization.getRegularizationRequestId(), actorId);
            if (request.notes() != null && !request.notes().isBlank()) {
                punch.setRemarks(request.notes().trim());
            }
            MissingPunch saved = missingPunchRepository.saveAndFlush(punch);
            auditService.record("MISSING_PUNCH_REGULARIZED", "MISSING_PUNCH",
                    saved.getMissingPunchId(),
                    Map.of(
                            "employeeId", saved.getEmployeeId(),
                            "regularizationRequestId",
                            regularization.getRegularizationRequestId()));
            Employee employee = employeeRepository.findActiveById(saved.getEmployeeId())
                    .orElse(null);
            String employeeName = employeeName(employee);
            workflowNotifier.notifyEmployeeManagerHr(
                    tenantId,
                    saved.getEmployeeId(),
                    "MISSING_PUNCH_RESOLVED",
                    "MISSING_PUNCH",
                    saved.getMissingPunchId(),
                    "/attendance/missing-punches",
                    Map.of(
                            "employeeName", employeeName == null ? "" : employeeName,
                            "date", saved.getAttendanceDate().toString()));
            return toResponse(saved, employee);
        });
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase();
        if (!Set.of(
                MissingPunch.STATUS_AUTO_DETECTED,
                MissingPunch.STATUS_REGULARIZED,
                MissingPunch.STATUS_IGNORED).contains(normalized)) {
            throw AttendanceValidation.validationError("Unknown missing punch status");
        }
        return normalized;
    }

    private Map<UUID, Employee> employees(List<MissingPunch> punches) {
        Set<UUID> ids = new HashSet<>();
        for (MissingPunch punch : punches) {
            ids.add(punch.getEmployeeId());
        }
        Map<UUID, Employee> employees = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Employee employee : employeeRepository.findActiveByIds(ids)) {
                employees.put(employee.getEmployeeId(), employee);
            }
        }
        return employees;
    }

    private MissingPunchResponse toResponse(MissingPunch punch, Employee employee) {
        return new MissingPunchResponse(
                punch.getMissingPunchId(),
                punch.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                punch.getAttendanceDate(),
                punch.getExpectedCheckInAt(),
                punch.getExpectedCheckOutAt(),
                punch.getActualCheckInAt(),
                punch.getActualCheckOutAt(),
                punch.getGapInMinutes(),
                punch.getGapOutMinutes(),
                punch.getPunchStatus(),
                punch.getDetectedAt(),
                punch.getRegularizationRequestId(),
                punch.getResolvedBy(),
                punch.getResolvedAt());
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
