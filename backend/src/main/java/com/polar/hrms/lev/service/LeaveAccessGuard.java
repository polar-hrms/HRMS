package com.polar.hrms.lev.service;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.config.LeaveProperties;
import com.polar.hrms.lev.repository.LeaveApprovalDelegationRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Object-level authorization for leave. Method security proves the caller holds
 * a relevant permission; this guard proves the target row is in the caller's
 * self, team or tenant scope.
 */
@Component
public class LeaveAccessGuard {

    public static final String TYPE_READ = "LEAVE_TYPE_READ";
    public static final String POLICY_READ = "LEAVE_POLICY_READ";
    public static final String SELF_CREATE = "LEAVE_REQUEST_SELF_CREATE";
    public static final String SELF_READ = "LEAVE_REQUEST_SELF_READ";
    public static final String REQUEST_READ = "LEAVE_REQUEST_READ";
    public static final String REQUEST_TEAM_READ = "LEAVE_REQUEST_READ_TEAM";
    public static final String REQUEST_APPROVE = "LEAVE_REQUEST_APPROVE";
    public static final String REQUEST_OVERRIDE = "LEAVE_REQUEST_OVERRIDE";
    public static final String BALANCE_SELF_READ = "LEAVE_BALANCE_SELF_READ";
    public static final String BALANCE_READ = "LEAVE_BALANCE_READ";
    public static final String BALANCE_TEAM_READ = "LEAVE_BALANCE_READ_TEAM";
    public static final String BALANCE_ADJUST = "LEAVE_BALANCE_ADJUST";
    public static final String BALANCE_INITIALIZE = "LEAVE_BALANCE_INITIALIZE";

    private static final int MAX_CHAIN_DEPTH = 50;

    private final EmployeeRepository employeeRepository;
    private final LeaveProperties properties;
    private final TeamLeadLookup teamLeadLookup;
    private final LeaveApprovalDelegationRepository delegationRepository;

    public LeaveAccessGuard(EmployeeRepository employeeRepository, LeaveProperties properties,
                            TeamLeadLookup teamLeadLookup,
                            LeaveApprovalDelegationRepository delegationRepository) {
        this.employeeRepository = employeeRepository;
        this.properties = properties;
        this.teamLeadLookup = teamLeadLookup;
        this.delegationRepository = delegationRepository;
    }

    public Employee requireSelf(AuthenticatedUser principal) {
        return findSelf(principal).orElseThrow(() -> new BusinessException(
                HttpStatus.NOT_FOUND,
                "NOT_FOUND",
                "No employee profile is linked to this account"));
    }

    public void requireRequestRead(Employee target, AuthenticatedUser principal) {
        if (isSelf(target, principal)
                && (hasAuthority(SELF_READ) || hasAuthority(SELF_CREATE))) {
            return;
        }
        if (hasAuthority(REQUEST_READ)) {
            return;
        }
        if (hasAuthority(REQUEST_TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        if (hasAuthority(REQUEST_APPROVE) && isActiveDelegate(principal)) {
            return;
        }
        throw forbidden("You do not have permission to view this employee's leave requests");
    }

    /**
     * Single-stage review. The applicant can never review their own request by
     * default. HR holders of tenant-wide request read are the fallback when no
     * manager is assigned; managers review their reporting chain.
     */
    public void requireRequestReview(Employee target, AuthenticatedUser principal) {
        if (!hasAuthority(REQUEST_APPROVE)) {
            throw forbidden("You do not have permission to review leave requests");
        }
        if (isSelf(target, principal)) {
            if (properties.isAllowSelfApproval()) {
                return;
            }
            throw LeaveValidation.selfApprovalForbidden();
        }
        if (hasAuthority(REQUEST_READ)) {
            return;
        }
        if (hasAuthority(REQUEST_TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        if (isActiveDelegate(principal)) {
            return;
        }
        throw forbidden("You do not have permission to review this employee's leave request");
    }

    public void requireBalanceRead(Employee target, AuthenticatedUser principal) {
        if (isSelf(target, principal)
                && (hasAuthority(BALANCE_SELF_READ) || hasAuthority(BALANCE_ADJUST))) {
            return;
        }
        if (hasAuthority(BALANCE_READ) || hasAuthority(BALANCE_ADJUST)) {
            return;
        }
        if (hasAuthority(BALANCE_TEAM_READ) && isManagedBy(target, principal)) {
            return;
        }
        throw forbidden("You do not have permission to view this employee's leave balance");
    }

    /**
     * Null means tenant-wide scope. A set means the caller may only see those
     * employee ids. An empty set means the caller has no team members.
     */
    public Set<UUID> requestEmployeeIds(AuthenticatedUser principal) {
        if (hasAuthority(REQUEST_READ)) {
            return null;
        }
        if (!hasAuthority(REQUEST_TEAM_READ)) {
            throw forbidden("You do not have permission to view leave requests");
        }
        return reportIds(principal);
    }

    public Set<UUID> balanceEmployeeIds(AuthenticatedUser principal) {
        if (hasAuthority(BALANCE_READ) || hasAuthority(BALANCE_ADJUST)) {
            return null;
        }
        if (!hasAuthority(BALANCE_TEAM_READ)) {
            throw forbidden("You do not have permission to view leave balances");
        }
        return reportIds(principal);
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

    private Set<UUID> reportIds(AuthenticatedUser principal) {
        Employee self = findSelf(principal)
                .orElseThrow(() -> forbidden("No employee profile is linked to this account"));
        Set<UUID> ids = new HashSet<>();
        collectReports(self.getEmployeeId(), ids, 0);
        // WF-ORG-002 / WF-LEAVE-003: team scope is the reporting chain plus the
        // members of the teams this employee leads.
        ids.addAll(teamLeadLookup.ledMemberIds(self.getTenantId(), self.getEmployeeId()));
        return ids;
    }

    private boolean isSelf(Employee target, AuthenticatedUser principal) {
        return findSelf(principal)
                .map(self -> self.getEmployeeId().equals(target.getEmployeeId()))
                .orElse(false);
    }

    private boolean isActiveDelegate(AuthenticatedUser principal) {
        Employee self = findSelf(principal).orElse(null);
        if (self == null) {
            return false;
        }
        return !delegationRepository.findActiveForDelegate(
                self.getEmployeeId(), LocalDate.now()).isEmpty();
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
        if (principal == null || principal.email() == null || principal.email().isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()));
    }

    private BusinessException forbidden(String message) {
        return new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
