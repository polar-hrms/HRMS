package com.polar.hrms.emp.service;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Object-level authorization for employee records.
 *
 * <p>Method security only proves that the caller holds a relevant permission.
 * This guard proves that the caller may see the specific employee: a global
 * reader ({@code EMPLOYEE_READ}), the employee themselves, or a manager whose
 * reporting chain reaches the target. Platform administrators have no tenant
 * context and are rejected by the tenant check in the service layer.</p>
 */
@Component
public class EmployeeAccessGuard {

    public static final String READ = "EMPLOYEE_READ";
    public static final String READ_SELF = "EMPLOYEE_READ_SELF";
    public static final String READ_TEAM = "EMPLOYEE_READ_TEAM";
    private static final int MAX_CHAIN_DEPTH = 50;

    private final EmployeeRepository employeeRepository;

    public EmployeeAccessGuard(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    public Employee requireReadable(Employee employee, AuthenticatedUser principal) {
        if (hasAuthority(READ)) {
            return employee;
        }
        Employee self = findSelf(principal).orElse(null);
        if (self != null && self.getEmployeeId().equals(employee.getEmployeeId())) {
            return employee;
        }
        if (hasAuthority(READ_TEAM) && self != null && isManagedBy(employee, self)) {
            return employee;
        }
        throw new BusinessException(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "You do not have permission to view this employee");
    }

    public Employee requireSelf(AuthenticatedUser principal) {
        return findSelf(principal)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "No employee profile is linked to this account"));
    }

    private Optional<Employee> findSelf(AuthenticatedUser principal) {
        if (principal == null) {
            return Optional.empty();
        }
        // D-59: the provisioned tenant_user mapping is authoritative; only an
        // unprovisioned employee falls back to the official email match.
        Optional<Employee> linked = employeeRepository
                .findActiveByTenantUserId(principal.userId());
        if (linked.isPresent()) {
            return linked;
        }
        if (principal.email() == null || principal.email().isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findActiveByOfficialEmail(principal.email());
    }

    /**
     * True when {@code viewer} appears in the reporting-manager chain above
     * {@code employee}. This includes indirect reports, bounded to guard
     * against accidental cycles in legacy data.
     */
    private boolean isManagedBy(Employee employee, Employee viewer) {
        Employee cursor = managerOf(employee);
        int depth = 0;
        while (cursor != null && depth++ < MAX_CHAIN_DEPTH) {
            if (cursor.getEmployeeId().equals(viewer.getEmployeeId())) {
                return true;
            }
            cursor = managerOf(cursor);
        }
        return false;
    }

    private Employee managerOf(Employee employee) {
        return employee.getReportingManagerId() == null
                ? null
                : employeeRepository.findActiveById(employee.getReportingManagerId()).orElse(null);
    }

    private boolean hasAuthority(String authority) {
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
