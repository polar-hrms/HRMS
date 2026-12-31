package com.polar.hrms.dashboard.service;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Permission and self-resolution helpers shared by the four dashboard
 * services. Method security proves the caller may reach an endpoint; this guard
 * decides which sections inside the response that caller may read and resolves
 * the employee row behind the JWT email (D-25 pattern).
 */
@Component
public class DashboardAccessGuard {

    public static final String EMPLOYEE_READ = "EMPLOYEE_READ";
    public static final String EMPLOYEE_READ_SELF = "EMPLOYEE_READ_SELF";
    public static final String EMPLOYEE_READ_TEAM = "EMPLOYEE_READ_TEAM";
    public static final String ATTENDANCE_READ = "ATTENDANCE_READ";
    public static final String ATTENDANCE_SELF_READ = "ATTENDANCE_SELF_READ";
    public static final String ATTENDANCE_TEAM_READ = "ATTENDANCE_TEAM_READ";
    public static final String ATTENDANCE_REGULARIZATION_READ = "ATTENDANCE_REGULARIZATION_READ";
    public static final String LEAVE_REQUEST_READ = "LEAVE_REQUEST_READ";
    public static final String LEAVE_REQUEST_SELF_READ = "LEAVE_REQUEST_SELF_READ";
    public static final String LEAVE_REQUEST_READ_TEAM = "LEAVE_REQUEST_READ_TEAM";
    public static final String LEAVE_BALANCE_SELF_READ = "LEAVE_BALANCE_SELF_READ";
    public static final String SHIFT_SELF_READ = "SHIFT_SELF_READ";

    private final EmployeeRepository employeeRepository;

    public DashboardAccessGuard(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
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

    public Employee requireSelf(AuthenticatedUser principal) {
        if (principal == null) {
            throw new EmployeeLinkRequiredException();
        }
        var linked = employeeRepository.findActiveByTenantUserId(principal.userId());
        if (linked.isPresent()) {
            return linked.get();
        }
        if (principal.email() == null || principal.email().isBlank()) {
            throw new EmployeeLinkRequiredException();
        }
        return employeeRepository.findActiveByOfficialEmail(principal.email())
                .orElseThrow(EmployeeLinkRequiredException::new);
    }

    /**
     * Entire reporting chain below the manager, resolved by one recursive CTE
     * capped at 50 levels. Empty when the manager has no reports.
     */
    public Set<UUID> reportIds(Employee manager) {
        return new HashSet<>(employeeRepository.findReportIdsRecursive(
                manager.getEmployeeId()));
    }
}
