package com.polar.hrms.search.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.search.dto.GlobalSearchResponse;
import com.polar.hrms.search.dto.GlobalSearchResponse.Item;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * GAP-M8-05: unified, permission-scoped search over employees and workflow
 * requests. Results are capped and deep-link to the owning module.
 */
@Service
public class GlobalSearchService {

    private static final int MAX_QUERY_LENGTH = 100;
    private static final int RESULT_CAP = 30;

    private final JdbcTemplate jdbcTemplate;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public GlobalSearchService(
            JdbcTemplate jdbcTemplate,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public GlobalSearchResponse search(String rawQuery, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "SEARCH_QUERY_TOO_LONG",
                    "Search query must be at most 100 characters");
        }
        if (query.length() < 2) {
            return new GlobalSearchResponse(List.of());
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            String pattern = "%" + query.toLowerCase(Locale.ROOT) + "%";
            UUID selfId = selfEmployeeId(tenantId, principal);
            List<UUID> managed = managedIds(tenantId, principal);
            managedIdsCache.set(managed);
            selfIdCache.set(selfId);
            try {
                List<Item> results = new ArrayList<>();
                results.addAll(searchEmployees(tenantId, principal, selfId, managed, pattern));
                results.addAll(searchRequests(tenantId, principal, selfId, managed, pattern));
                return new GlobalSearchResponse(results.stream().limit(RESULT_CAP).toList());
            } finally {
                managedIdsCache.remove();
                selfIdCache.remove();
            }
        });
    }

    private List<Item> searchEmployees(
            UUID tenantId, AuthenticatedUser principal, UUID selfId,
            List<UUID> managed, String pattern) {
        String scope;
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(pattern);
        args.add(pattern);
        args.add(pattern);
        if (has(principal, "EMPLOYEE_READ")) {
            scope = "";
        } else if (has(principal, "EMPLOYEE_READ_TEAM")) {
            if (managed.isEmpty()) {
                return List.of();
            }
            scope = " AND employee_id IN (" + placeholders(managed.size()) + ")";
            args.addAll(managed);
        } else if (selfId != null && has(principal, "EMPLOYEE_READ_SELF")) {
            scope = " AND employee_id = ?";
            args.add(selfId);
        } else {
            return List.of();
        }
        args.add(8);
        String sql = """
                SELECT employee_id, employee_code,
                       trim(first_name || ' ' || COALESCE(last_name, '')) AS full_name,
                       official_email, employment_status
                  FROM polar_emp.emp_employees
                 WHERE tenant_id = ? AND is_deleted = FALSE
                   AND (lower(employee_code) LIKE ? OR lower(first_name) LIKE ?
                        OR lower(COALESCE(last_name, '')) LIKE ?
                        OR lower(trim(first_name || ' ' || COALESCE(last_name, ''))) LIKE ?)
                """ + scope + " ORDER BY first_name, last_name LIMIT ?";
        args.add(1, pattern);
        return jdbcTemplate.query(sql, (rs, rowNum) -> new Item(
                "EMPLOYEE",
                rs.getString("employee_id"),
                rs.getString("full_name"),
                rs.getString("employee_code") + " · " + rs.getString("employment_status"),
                "/dashboard/employees/" + rs.getString("employee_id")), args.toArray());
    }

    private List<Item> searchRequests(
            UUID tenantId, AuthenticatedUser principal, UUID selfId,
            List<UUID> managed, String pattern) {
        List<Item> results = new ArrayList<>();
        // Leave requests
        Scope leaveScope = scope(principal, selfId, managed,
                has(principal, "LEAVE_REQUEST_READ"),
                has(principal, "LEAVE_REQUEST_READ_TEAM")
                        || has(principal, "LEAVE_REQUEST_APPROVE"),
                has(principal, "LEAVE_REQUEST_SELF_READ"), "lr.employee_id");
        if (leaveScope != null) {
            List<Object> args = requestArgs(tenantId, pattern);
            appendScope(leaveScope, args);
            args.add(8);
            results.addAll(jdbcTemplate.query("""
                    SELECT lr.leave_request_id AS id, lr.request_status AS status,
                           trim(e.first_name || ' ' || COALESCE(e.last_name, '')) AS employee_name
                      FROM polar_lev.lev_leave_requests lr
                      JOIN polar_emp.emp_employees e
                        ON e.tenant_id = lr.tenant_id AND e.employee_id = lr.employee_id
                     WHERE lr.tenant_id = ? AND lr.is_deleted = FALSE
                       AND (CAST(lr.leave_request_id AS text) ILIKE ?
                            OR lower(trim(e.first_name || ' ' || COALESCE(e.last_name, ''))) ILIKE ?
                            OR lower(lr.request_status) ILIKE ? OR lower('leave') ILIKE ?)
                    """ + leaveScope.sql() + " LIMIT ?", (rs, rowNum) -> new Item(
                    "LEAVE", rs.getString("id"),
                    "Leave request · " + rs.getString("employee_name"),
                    "Status " + rs.getString("status"),
                    "/dashboard/leave/approvals"), args.toArray()));
        }
        // Attendance regularization
        Scope regScope = scope(principal, selfId, managed,
                has(principal, "ATTENDANCE_REGULARIZATION_READ"),
                has(principal, "ATTENDANCE_REGULARIZATION_REVIEW"),
                has(principal, "ATTENDANCE_REGULARIZATION_SELF_CREATE")
                        || has(principal, "ATTENDANCE_REGULARIZATION_READ"),
                "r.employee_id");
        if (regScope != null) {
            List<Object> args = requestArgs(tenantId, pattern);
            appendScope(regScope, args);
            args.add(8);
            results.addAll(jdbcTemplate.query("""
                    SELECT r.regularization_request_id AS id, r.request_status AS status,
                           trim(e.first_name || ' ' || COALESCE(e.last_name, '')) AS employee_name
                      FROM polar_att.att_regularization_requests r
                      JOIN polar_emp.emp_employees e
                        ON e.tenant_id = r.tenant_id AND e.employee_id = r.employee_id
                     WHERE r.tenant_id = ? AND r.is_deleted = FALSE
                       AND (CAST(r.regularization_request_id AS text) ILIKE ?
                            OR lower(trim(e.first_name || ' ' || COALESCE(e.last_name, ''))) ILIKE ?
                            OR lower(r.request_status) ILIKE ? OR lower('attendance regularization') ILIKE ?)
                    """ + regScope.sql() + " LIMIT ?", (rs, rowNum) -> new Item(
                    "REGULARIZATION", rs.getString("id"),
                    "Attendance regularization · " + rs.getString("employee_name"),
                    "Status " + rs.getString("status"),
                    "/dashboard/attendance/regularization/review"), args.toArray()));
        }
        // Overtime
        // Overtime list requires ATTENDANCE_READ (tenant-wide); there is no
        // team-scoped or self-scoped overtime list endpoint.
        Scope otScope = has(principal, "ATTENDANCE_READ")
                ? new Scope("", "ALL") : null;
        if (otScope != null) {
            List<Object> args = requestArgs(tenantId, pattern);
            appendScope(otScope, args);
            args.add(8);
            results.addAll(jdbcTemplate.query("""
                    SELECT o.overtime_entry_id AS id, o.approval_status AS status,
                           trim(e.first_name || ' ' || COALESCE(e.last_name, '')) AS employee_name
                      FROM polar_att.att_overtime_entries o
                      JOIN polar_emp.emp_employees e
                        ON e.tenant_id = o.tenant_id AND e.employee_id = o.employee_id
                     WHERE o.tenant_id = ? AND o.is_deleted = FALSE
                       AND (CAST(o.overtime_entry_id AS text) ILIKE ?
                            OR lower(trim(e.first_name || ' ' || COALESCE(e.last_name, ''))) ILIKE ?
                            OR lower(o.approval_status) ILIKE ? OR lower('overtime') ILIKE ?)
                    """ + otScope.sql() + " LIMIT ?", (rs, rowNum) -> new Item(
                    "OVERTIME", rs.getString("id"),
                    "Overtime · " + rs.getString("employee_name"),
                    "Status " + rs.getString("status"),
                    "/dashboard/attendance/overtime"), args.toArray()));
        }
        // Shift swap: list requires SHIFT_SWAP_REVIEW (tenant-wide) or
        // SHIFT_SWAP_CREATE (own requests as requester or target).
        boolean swapReview = has(principal, "SHIFT_SWAP_REVIEW");
        boolean swapOwn = has(principal, "SHIFT_SWAP_CREATE");
        if (swapReview || (swapOwn && selfId != null)) {
            List<Object> args = requestArgs(tenantId, pattern);
            String swapCondition = swapReview ? ""
                    : " AND (s.requester_id = ? OR s.target_employee_id = ?)";
            if (!swapReview) {
                args.add(selfId);
                args.add(selfId);
            }
            args.add(8);
            results.addAll(jdbcTemplate.query("""
                    SELECT s.swap_request_id AS id, s.request_status AS status,
                           trim(e.first_name || ' ' || COALESCE(e.last_name, '')) AS employee_name
                      FROM polar_shift.shift_swap_requests s
                      JOIN polar_emp.emp_employees e
                        ON e.tenant_id = s.tenant_id AND e.employee_id = s.requester_id
                     WHERE s.tenant_id = ? AND s.is_deleted = FALSE
                       AND (CAST(s.swap_request_id AS text) ILIKE ?
                            OR lower(trim(e.first_name || ' ' || COALESCE(e.last_name, ''))) ILIKE ?
                            OR lower(s.request_status) ILIKE ? OR lower('shift swap') ILIKE ?)
                    """ + swapCondition + " LIMIT ?",
                    (rs, rowNum) -> new Item(
                            "SHIFT_SWAP", rs.getString("id"),
                            "Shift swap · " + rs.getString("employee_name"),
                            "Status " + rs.getString("status"),
                            "/dashboard/shifts/swaps"), args.toArray()));
        }
        return results;
    }

    private Scope scope(
            AuthenticatedUser principal, UUID selfId, List<UUID> managed,
            boolean tenantWide, boolean teamWide, boolean selfAllowed,
            String employeeColumn) {
        if (tenantWide) {
            return new Scope("", "ALL");
        }
        if (teamWide) {
            if (managed.isEmpty()) {
                return null;
            }
            return new Scope(
                    " AND " + employeeColumn + " IN (" + placeholders(managed.size()) + ")",
                    "TEAM");
        }
        if (selfAllowed && selfId != null) {
            return new Scope(" AND " + employeeColumn + " = ?", "SELF");
        }
        return null;
    }

    private List<Object> requestArgs(UUID tenantId, String pattern) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(pattern);
        args.add(pattern);
        args.add(pattern);
        args.add(pattern);
        return args;
    }

    private void appendScope(Scope scope, List<Object> args) {
        if ("TEAM".equals(scope.mode())) {
            args.addAll(managedIdsCache.get());
        } else if ("SELF".equals(scope.mode())) {
            args.add(selfIdCache.get());
        }
    }

    // Values set by search() for the current call only (single-threaded request scope use).
    private final ThreadLocal<List<UUID>> managedIdsCache = new ThreadLocal<>();
    private final ThreadLocal<UUID> selfIdCache = new ThreadLocal<>();

    private UUID selfEmployeeId(UUID tenantId, AuthenticatedUser principal) {
        List<UUID> rows = jdbcTemplate.query("""
                SELECT employee_id FROM polar_emp.emp_employees
                 WHERE tenant_id = ? AND is_deleted = FALSE
                   AND (tenant_user_id = ? OR lower(official_email) = lower(?))
                 LIMIT 1
                """, (rs, rowNum) -> (UUID) rs.getObject(1),
                tenantId, principal.userId(), principal.email());
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<UUID> managedIds(UUID tenantId, AuthenticatedUser principal) {
        UUID self = selfEmployeeId(tenantId, principal);
        if (self == null) {
            return List.of();
        }
        return jdbcTemplate.query("""
                WITH RECURSIVE managed AS (
                    SELECT employee_id FROM polar_emp.emp_employees
                     WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                    UNION
                    SELECT e.employee_id FROM polar_emp.emp_employees e
                    JOIN managed m ON e.reporting_manager_id = m.employee_id
                    WHERE e.tenant_id = ? AND e.is_deleted = FALSE
                )
                SELECT employee_id FROM managed
                UNION
                SELECT m.employee_id
                  FROM polar_org.org_team_members m
                  JOIN polar_org.org_teams t
                    ON t.team_id = m.team_id AND t.tenant_id = m.tenant_id
                   AND t.is_deleted = FALSE AND t.is_active = TRUE
                 WHERE m.tenant_id = ? AND m.is_deleted = FALSE
                   AND m.effective_from <= CURRENT_DATE
                   AND (m.effective_to IS NULL OR m.effective_to >= CURRENT_DATE)
                   AND (t.lead_employee_id = ?
                        OR EXISTS (SELECT 1 FROM polar_org.org_team_members l
                                    WHERE l.team_id = t.team_id
                                      AND l.tenant_id = t.tenant_id
                                      AND l.employee_id = ?
                                      AND l.role = 'LEAD'
                                      AND l.is_deleted = FALSE
                                      AND l.effective_from <= CURRENT_DATE
                                      AND (l.effective_to IS NULL
                                           OR l.effective_to >= CURRENT_DATE)))
                """, (rs, rowNum) -> (UUID) rs.getObject(1),
                tenantId, self, tenantId, tenantId, self, self);
    }

    private static boolean has(AuthenticatedUser principal, String permission) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(permission);
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    private record Scope(String sql, String mode) {
    }
}
