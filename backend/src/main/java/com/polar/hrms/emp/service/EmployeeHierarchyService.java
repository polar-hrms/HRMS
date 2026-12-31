package com.polar.hrms.emp.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.EmployeeHierarchyResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Ancestors and descendants for the reporting hierarchy endpoint. Depth is
 * bounded so a legacy cycle cannot run away.
 */
@Service
public class EmployeeHierarchyService {

    private static final int MAX_DEPTH = 10;

    private final EmployeeRepository employeeRepository;
    private final DesignationRepository designationRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public EmployeeHierarchyService(EmployeeRepository employeeRepository,
                                    DesignationRepository designationRepository,
                                    EmployeeAccessGuard accessGuard,
                                    TenantAwareTransactionCallback transactionCallback,
                                    AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.designationRepository = designationRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public EmployeeHierarchyResponse hierarchy(UUID employeeId, int depth,
                                               AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        int boundedDepth = Math.min(Math.max(depth, 0), MAX_DEPTH);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Employee"));
            accessGuard.requireReadable(employee, principal);

            List<EmployeeHierarchyResponse> ancestors = new ArrayList<>();
            Employee cursor = managerOf(employee);
            int level = 1;
            while (cursor != null && level <= MAX_DEPTH) {
                ancestors.add(toResponse(cursor, level, List.of(), List.of()));
                cursor = managerOf(cursor);
                level++;
            }

            List<EmployeeHierarchyResponse> descendants = new ArrayList<>();
            if (boundedDepth > 0) {
                collectDescendants(employee.getEmployeeId(), 1, boundedDepth, descendants);
            }
            return toResponse(employee, 0, ancestors, descendants);
        });
    }

    private void collectDescendants(UUID managerId, int level, int maxDepth,
                                    List<EmployeeHierarchyResponse> collected) {
        if (level > maxDepth) {
            return;
        }
        for (Employee report : employeeRepository.findDirectReports(managerId)) {
            collected.add(toResponse(report, level, List.of(), List.of()));
            collectDescendants(report.getEmployeeId(), level + 1, maxDepth, collected);
        }
    }

    private Employee managerOf(Employee employee) {
        return employee.getReportingManagerId() == null ? null
                : employeeRepository.findActiveById(employee.getReportingManagerId())
                        .orElse(null);
    }

    private EmployeeHierarchyResponse toResponse(
            Employee employee, int level,
            List<EmployeeHierarchyResponse> ancestors,
            List<EmployeeHierarchyResponse> descendants) {
        String designation = employee.getDesignationId() == null ? null
                : designationRepository.findActiveById(employee.getDesignationId())
                        .map(existing -> existing.getDesignationName()).orElse(null);
        String fullName = String.join(" ",
                        employee.getFirstName(),
                        Optional.ofNullable(employee.getMiddleName()).orElse(""),
                        employee.getLastName())
                .replaceAll("\\s+", " ")
                .trim();
        return new EmployeeHierarchyResponse(
                employee.getEmployeeId(),
                employee.getEmployeeCode(),
                fullName,
                designation,
                employee.getReportingManagerId(),
                level,
                ancestors,
                descendants);
    }
}
