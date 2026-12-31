package com.polar.hrms.emp.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeHistoryResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.mapper.EmpMapper;
import com.polar.hrms.emp.repository.EmployeeHistoryRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EmployeeHistoryService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeHistoryRepository historyRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public EmployeeHistoryService(
            EmployeeRepository employeeRepository,
            EmployeeHistoryRepository historyRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.historyRepository = historyRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public List<EmployeeHistoryResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Employee"));
            accessGuard.requireReadable(employee, principal);
            return historyRepository.findForEmployee(employeeId).stream()
                    .map(EmpMapper::toResponse)
                    .toList();
        });
    }
}
