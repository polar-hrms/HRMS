package com.polar.hrms.shift.service;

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
import java.util.UUID;

/**
 * Object-level authorization for shift assignments.
 *
 * <p>Method security proves the caller holds a shift permission. This guard
 * additionally proves that a self-service caller may see the specific
 * employee. Tenant-wide assignment readers pass without an employee lookup.</p>
 */
@Component
public class ShiftAccessGuard {

    public static final String ASSIGNMENT_READ = "SHIFT_ASSIGNMENT_READ";
    public static final String SELF_READ = "SHIFT_SELF_READ";

    private final EmployeeRepository employeeRepository;

    public ShiftAccessGuard(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    public Employee requireSelf(AuthenticatedUser principal) {
        return findSelf(principal)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "No employee profile is linked to this account"));
    }

    public void requireAssignmentRead(UUID employeeId, AuthenticatedUser principal) {
        if (hasAuthority(ASSIGNMENT_READ)) {
            return;
        }
        if (hasAuthority(SELF_READ)) {
            Employee self = findSelf(principal).orElse(null);
            if (self != null && self.getEmployeeId().equals(employeeId)) {
                return;
            }
        }
        throw new BusinessException(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "You do not have permission to view this employee's shift assignments");
    }

    private Optional<Employee> findSelf(AuthenticatedUser principal) {
        if (principal == null || principal.email() == null || principal.email().isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()));
    }

    public boolean hasAuthority(String authority) {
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
