package com.polar.hrms.att.service;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Object-level authorization for attendance.
 *
 * <p>Method security proves the caller holds a relevant permission. Tenant
 * readers pass directly. Team readers must appear in the target employee's
 * reporting chain. Platform administrators have no tenant context and are
 * rejected by the tenant check in each service.</p>
 */
@Component
public class AttendanceAccessGuard {

    public static final String READ = "ATTENDANCE_READ";
    public static final String WRITE = "ATTENDANCE_WRITE";
    public static final String TEAM_READ = "ATTENDANCE_TEAM_READ";
    public static final String SELF_READ = "ATTENDANCE_SELF_READ";
    public static final String REGULARIZATION_READ = "ATTENDANCE_REGULARIZATION_READ";
    public static final String REGULARIZATION_REVIEW = "ATTENDANCE_REGULARIZATION_REVIEW";
    public static final String REGULARIZATION_SELF_CREATE =
            "ATTENDANCE_REGULARIZATION_SELF_CREATE";
    private static final int MAX_CHAIN_DEPTH = 50;

    private final EmployeeRepository employeeRepository;
    private final TeamLeadLookup teamLeadLookup;

    public AttendanceAccessGuard(EmployeeRepository employeeRepository,
                                 TeamLeadLookup teamLeadLookup) {
        this.employeeRepository = employeeRepository;
        this.teamLeadLookup = teamLeadLookup;
    }

    public Employee requireSelf(AuthenticatedUser principal) {
        return findSelf(principal)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "No employee profile is linked to this account"));
    }

    public void requireAttendanceRead(Employee target, AuthenticatedUser principal) {
        if (hasAuthority(READ)) {
            return;
        }
        if (hasAuthority(SELF_READ) && isSelf(target, principal)) {
            return;
        }
        if (hasAuthority(TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        throw forbidden("You do not have permission to view this employee's attendance");
    }

    public void requireRegularizationRead(Employee target, AuthenticatedUser principal) {
        if (hasAuthority(REGULARIZATION_READ) && isSelf(target, principal)) {
            return;
        }
        if (hasAuthority(REGULARIZATION_SELF_CREATE) && isSelf(target, principal)) {
            return;
        }
        if (!hasAuthority(REGULARIZATION_READ) && !hasAuthority(REGULARIZATION_REVIEW)) {
            throw forbidden("You do not have permission to view attendance regularization requests");
        }
        if (hasAuthority(READ)) {
            return;
        }
        if (hasAuthority(TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        throw forbidden("You do not have permission to view this employee's regularization requests");
    }

    public void requireRegularizationReview(Employee target, AuthenticatedUser principal) {
        if (!hasAuthority(REGULARIZATION_REVIEW)) {
            throw forbidden("You do not have permission to review attendance regularization requests");
        }
        // WF-ATT-001: never allow self-review, including for HR/Tenant Admin.
        // Leave approval blocks self-approval the same way.
        if (isSelf(target, principal)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ATTENDANCE_SELF_REVIEW_FORBIDDEN",
                    "You cannot review your own attendance regularization request");
        }
        if (hasAuthority(READ)) {
            return;
        }
        if (hasAuthority(TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        throw forbidden("You do not have permission to review this employee's regularization requests");
    }

    /**
     * WF-ATT-003: overtime review follows the same rule as regularization.
     * Self-review is always blocked, including for HR/Tenant Admin. A caller
     * with tenant-wide attendance write (HR/Tenant Admin) may review any other
     * employee; a manager-level reviewer must appear in the reporting chain or
     * lead a team that contains the employee.
     */
    public void requireOvertimeReview(Employee target, AuthenticatedUser principal) {
        if (!hasAuthority(WRITE) && !hasAuthority(REGULARIZATION_REVIEW)) {
            throw forbidden("You do not have permission to review overtime entries");
        }
        if (target != null && isSelf(target, principal)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "ATTENDANCE_SELF_REVIEW_FORBIDDEN",
                    "You cannot review your own overtime entry");
        }
        if (hasAuthority(WRITE)) {
            return;
        }
        if (hasAuthority(REGULARIZATION_REVIEW) && target != null
                && isManagedBy(target, principal)) {
            return;
        }
        throw forbidden("You do not have permission to review this employee's overtime entries");
    }

    /**
     * Null means tenant-wide scope. A set means the caller may only see those
     * employee ids. An empty set means the caller has no team members.
     */
    public Set<UUID> readableEmployeeIds(AuthenticatedUser principal) {
        if (hasAuthority(READ)) {
            return null;
        }
        if (!hasAuthority(TEAM_READ)) {
            throw forbidden("You do not have permission to view attendance records");
        }
        Employee self = findSelf(principal)
                .orElseThrow(() -> forbidden("No employee profile is linked to this account"));
        Set<UUID> ids = new HashSet<>();
        collectReports(self.getEmployeeId(), ids, 0);
        // WF-ORG-002: team scope is the reporting chain plus led-team members.
        ids.addAll(teamLeadLookup.ledMemberIds(self.getTenantId(), self.getEmployeeId()));
        return ids;
    }

    public Set<UUID> regularizationEmployeeIds(AuthenticatedUser principal) {
        if (!hasAuthority(REGULARIZATION_READ) && !hasAuthority(REGULARIZATION_REVIEW)) {
            throw forbidden("You do not have permission to view attendance regularization requests");
        }
        if (hasAuthority(READ)) {
            return null;
        }
        Employee self = findSelf(principal)
                .orElseThrow(() -> forbidden("No employee profile is linked to this account"));
        Set<UUID> ids = new HashSet<>();
        collectReports(self.getEmployeeId(), ids, 0);
        ids.addAll(teamLeadLookup.ledMemberIds(self.getTenantId(), self.getEmployeeId()));
        return ids;
    }

    public boolean canReadAll(AuthenticatedUser principal) {
        return hasAuthority(READ);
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

    private boolean isSelf(Employee target, AuthenticatedUser principal) {
        return findSelf(principal)
                .map(self -> self.getEmployeeId().equals(target.getEmployeeId()))
                .orElse(false);
    }

    private boolean isManagedBy(Employee target, AuthenticatedUser principal) {
        Employee self = findSelf(principal).orElse(null);
        if (self == null) {
            return false;
        }
        if (teamLeadLookup.isLeadOf(self.getTenantId(), self.getEmployeeId(),
                target.getEmployeeId())) {
            return true;
        }
        Employee cursor = managerOf(target);
        int depth = 0;
        while (cursor != null && depth++ < MAX_CHAIN_DEPTH) {
            if (cursor.getEmployeeId().equals(self.getEmployeeId())) {
                return true;
            }
            cursor = managerOf(cursor);
        }
        return false;
    }

    private void collectReports(UUID managerId, Set<UUID> collected, int depth) {
        if (depth >= MAX_CHAIN_DEPTH) {
            return;
        }
        for (Employee report : employeeRepository.findDirectReports(managerId)) {
            if (collected.add(report.getEmployeeId())) {
                collectReports(report.getEmployeeId(), collected, depth + 1);
            }
        }
    }

    private Employee managerOf(Employee employee) {
        return employee.getReportingManagerId() == null
                ? null
                : employeeRepository.findActiveById(employee.getReportingManagerId()).orElse(null);
    }

    private Optional<Employee> findSelf(AuthenticatedUser principal) {
        if (principal == null) {
            return Optional.empty();
        }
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

    private BusinessException forbidden(String message) {
        return new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
