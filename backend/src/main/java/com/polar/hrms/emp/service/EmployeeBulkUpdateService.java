package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeBulkUpdateRequest;
import com.polar.hrms.emp.dto.EmployeeBulkUpdateResponse;
import com.polar.hrms.emp.dto.EmployeeRequest;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftAssignmentRequest;
import com.polar.hrms.shift.service.ShiftAssignmentService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * GAP-M4-01: bulk update of safe employee fields through the existing
 * employee update rules (validation, history, audit). Shift changes reuse the
 * shift-assignment service.
 */
@Service
public class EmployeeBulkUpdateService {

    private final EmployeeService employeeService;
    private final EmployeeRepository employeeRepository;
    private final ShiftAssignmentService shiftAssignmentService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public EmployeeBulkUpdateService(
            EmployeeService employeeService,
            EmployeeRepository employeeRepository,
            ShiftAssignmentService shiftAssignmentService,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.employeeService = employeeService;
        this.employeeRepository = employeeRepository;
        this.shiftAssignmentService = shiftAssignmentService;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public EmployeeBulkUpdateResponse bulkUpdate(
            EmployeeBulkUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        boolean hasField = request.departmentId() != null
                || request.reportingManagerId() != null
                || request.workLocationId() != null
                || request.employeeCategoryId() != null
                || request.shiftId() != null;
        if (!hasField) {
            throw OrgValidation.validationError(
                    "At least one bulk update field must be supplied");
        }
        if (request.shiftId() != null && !hasAuthority("SHIFT_ASSIGNMENT_WRITE")) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Shift assignment write permission is required for shift bulk updates");
        }
        List<UUID> employeeIds = request.employeeIds() == null
                ? List.of()
                : request.employeeIds().stream().filter(Objects::nonNull).distinct().toList();
        if (employeeIds.isEmpty()) {
            throw OrgValidation.validationError("At least one employee is required");
        }

        int updated = 0;
        List<EmployeeBulkUpdateResponse.Failure> failures = new ArrayList<>();
        for (UUID employeeId : employeeIds) {
            try {
                Employee existing = transactionCallback.executeInTenant(tenantId, () ->
                        employeeRepository.findActiveById(employeeId).orElse(null));
                if (existing == null) {
                    failures.add(new EmployeeBulkUpdateResponse.Failure(
                            employeeId, "Employee not found in this tenant"));
                    continue;
                }
                EmployeeRequest updateRequest = toUpdateRequest(existing, request);
                employeeService.update(employeeId, updateRequest, principal);
                if (request.shiftId() != null) {
                    LocalDate effectiveFrom = request.effectiveFrom() == null
                            ? LocalDate.now()
                            : request.effectiveFrom();
                    shiftAssignmentService.assign(
                            employeeId,
                            new ShiftAssignmentRequest(
                                    request.shiftId(),
                                    effectiveFrom,
                                    null,
                                    request.changeReason()),
                            principal);
                }
                updated++;
            } catch (RuntimeException exception) {
                failures.add(new EmployeeBulkUpdateResponse.Failure(
                        employeeId,
                        exception.getMessage() == null
                                ? "Employee could not be updated"
                                : exception.getMessage()));
            }
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("requested", employeeIds.size());
        metadata.put("updated", updated);
        metadata.put("failed", failures.size());
        metadata.put("fields", updatedFields(request));
        int updatedCount = updated;
        transactionCallback.executeInTenant(tenantId, () -> {
            auditService.record(
                    "EMPLOYEE_BULK_UPDATED",
                    "EMPLOYEE_BULK",
                    employeeIds.get(0),
                    metadata);
            return null;
        });

        return new EmployeeBulkUpdateResponse(
                employeeIds.size(), updatedCount, failures.size(), failures);
    }

    private EmployeeRequest toUpdateRequest(Employee existing, EmployeeBulkUpdateRequest request) {
        return new EmployeeRequest(
                existing.getEmployeeCode(),
                existing.getFirstName(),
                existing.getMiddleName(),
                existing.getLastName(),
                existing.getDateOfBirth(),
                existing.getGender(),
                existing.getGenderId(),
                existing.getMaritalStatusId(),
                existing.getPersonalEmail(),
                existing.getOfficialEmail(),
                existing.getContactNumber(),
                existing.getDateOfJoining(),
                request.departmentId() != null
                        ? request.departmentId()
                        : existing.getDepartmentId(),
                existing.getDesignationId(),
                request.reportingManagerId() != null
                        ? request.reportingManagerId()
                        : existing.getReportingManagerId(),
                existing.getEmploymentTypeId(),
                request.workLocationId() != null
                        ? request.workLocationId()
                        : existing.getWorkLocationId(),
                existing.getQualification(),
                existing.getWorkExperienceYears(),
                existing.getProfilePhotoUrl(),
                request.employeeCategoryId() != null
                        ? request.employeeCategoryId()
                        : existing.getEmployeeCategoryId());
    }

    private static List<String> updatedFields(EmployeeBulkUpdateRequest request) {
        List<String> fields = new ArrayList<>();
        if (request.departmentId() != null) {
            fields.add("departmentId");
        }
        if (request.reportingManagerId() != null) {
            fields.add("reportingManagerId");
        }
        if (request.workLocationId() != null) {
            fields.add("workLocationId");
        }
        if (request.employeeCategoryId() != null) {
            fields.add("employeeCategoryId");
        }
        if (request.shiftId() != null) {
            fields.add("shiftId");
        }
        return fields;
    }

    private static boolean hasAuthority(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
