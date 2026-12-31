package com.polar.hrms.lev;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.att.AttendanceITSupport;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared HTTP and database helpers for the Phase 7 leave integration tests.
 * The session, employee, and tenant-user provisioning helpers are inherited
 * from the Phase 6 attendance test support.
 */
public abstract class LeaveITSupport extends AttendanceITSupport {

    protected JsonNode createLeaveType(
            Session session, String code, String name, boolean paid) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeCode", code);
        body.put("leaveTypeName", name);
        body.put("paid", paid);
        body.put("description", "Phase 7 test leave type");
        body.put("active", true);
        ResponseEntity<JsonNode> created = exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/types",
                body,
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    protected JsonNode createLeavePolicy(
            Session session,
            String leaveTypeId,
            BigDecimal entitlement,
            boolean halfDayAllowed,
            BigDecimal maxCarryForward,
            Integer maxConsecutiveDays) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", entitlement);
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", maxCarryForward != null);
        if (maxCarryForward != null) {
            body.put("maxCarryForwardDays", maxCarryForward);
        }
        if (maxConsecutiveDays != null) {
            body.put("maxConsecutiveDays", maxConsecutiveDays);
        }
        body.put("halfDayAllowed", halfDayAllowed);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> created = exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/policies",
                body,
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    protected ResponseEntity<JsonNode> applyLeave(
            Session session,
            String leaveTypeId,
            LocalDate startDate,
            LocalDate endDate,
            boolean halfDay,
            String halfDaySide,
            String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("startDate", startDate.toString());
        body.put("endDate", endDate.toString());
        body.put("halfDay", halfDay);
        if (halfDaySide != null) {
            body.put("halfDaySide", halfDaySide);
        }
        body.put("reason", reason);
        return exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/requests",
                body,
                session.token());
    }

    protected Scenario setupScenario(
            PostgreSQLContainer<?> postgres,
            String prefix,
            boolean halfDayAllowed) {
        Session admin = registerAndLogin(prefix);
        String email = "employee-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                postgres, admin, email, "EMPLOYEE", "Eli", "Employee");
        String employeeId = findEmployeeId(admin, email);
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(
                admin,
                leaveTypeId,
                new BigDecimal("12.00"),
                halfDayAllowed,
                null,
                null);
        return new Scenario(admin, employee, employeeId, leaveTypeId, null, null);
    }

    protected Scenario setupTeamScenario(
            PostgreSQLContainer<?> postgres, String prefix, boolean halfDayAllowed) {
        Session admin = registerAndLogin(prefix);
        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                postgres, admin, managerEmail, "MANAGER", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);

        String employeeEmail = "employee-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                postgres,
                admin,
                employeeEmail,
                "EMPLOYEE",
                "Eli",
                "Employee",
                managerEmployeeId);
        String employeeId = findEmployeeId(admin, employeeEmail);

        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(
                admin,
                leaveTypeId,
                new BigDecimal("12.00"),
                halfDayAllowed,
                null,
                null);
        return new Scenario(
                admin, employee, employeeId, leaveTypeId, manager, managerEmployeeId);
    }

    protected ResponseEntity<JsonNode> approveLeave(
            Session session, String requestId, String remarks) {
        Map<String, Object> body = new HashMap<>();
        if (remarks != null) {
            body.put("reviewRemarks", remarks);
        }
        return exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/requests/" + requestId + "/approve",
                body,
                session.token());
    }

    protected ResponseEntity<JsonNode> rejectLeave(
            Session session, String requestId, String remarks) {
        Map<String, Object> body = new HashMap<>();
        if (remarks != null) {
            body.put("reviewRemarks", remarks);
        }
        return exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/requests/" + requestId + "/reject",
                body,
                session.token());
    }

    protected ResponseEntity<JsonNode> cancelLeave(
            Session session, String requestId, String reason) {
        Map<String, Object> body = new HashMap<>();
        if (reason != null) {
            body.put("cancellationReason", reason);
        }
        return exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/leave/requests/" + requestId + "/cancel",
                body,
                session.token());
    }

    protected LocalDate nextWorkingDay() {
        LocalDate date = LocalDate.now().plusDays(1);
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY
                || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plusDays(1);
        }
        return date;
    }

    protected LocalDate nextWorkingWeek() {
        LocalDate date = nextWorkingDay();
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY
                || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plusDays(1);
        }
        return date;
    }

    protected JsonNode asNode(ResponseEntity<JsonNode> response) {
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    protected String requestId(ResponseEntity<JsonNode> response) {
        return asNode(response).get("request").get("leaveRequestId").asString();
    }

    protected Map<String, Object> findBalance(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            String leaveTypeId,
            int year) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        List<Map<String, Object>> rows = owner.queryForList("""
                SELECT leave_balance_id, balance_days, used_days, opening_days,
                       adjusted_days, accrued_days, carried_forward_days
                FROM polar_lev.lev_leave_balances
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND balance_year = ?
                  AND is_deleted = FALSE
                """, tenantId, employeeId, leaveTypeId, year);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    protected List<Map<String, Object>> ledgerRows(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            String leaveTypeId,
            int year) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        return owner.queryForList("""
                SELECT entry_type, amount_days, reference_type, reference_id
                FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND balance_year = ?
                ORDER BY created_at ASC, leave_ledger_id ASC
                """, tenantId, employeeId, leaveTypeId, year);
    }

    protected List<Map<String, Object>> attendanceRows(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            LocalDate from,
            LocalDate to) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        return owner.queryForList("""
                SELECT attendance_date, attendance_status, check_in_at, check_out_at
                FROM polar_att.att_records
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND attendance_date BETWEEN ? AND ?
                  AND is_deleted = FALSE
                ORDER BY attendance_date ASC
                """, tenantId, employeeId, from, to);
    }

    protected List<String> attendanceHistoryTypes(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            LocalDate from,
            LocalDate to) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        return owner.queryForList("""
                SELECT h.change_type
                FROM polar_att.att_attendance_history h
                JOIN polar_att.att_records r ON r.attendance_id = h.attendance_id
                WHERE h.tenant_id = ? AND r.employee_id = ?::uuid
                  AND r.attendance_date BETWEEN ? AND ?
                ORDER BY h.created_at ASC
                """, String.class, tenantId, employeeId, from, to);
    }

    protected void insertAttendanceStamp(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            LocalDate date) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        owner.update("""
                INSERT INTO polar_att.att_records
                    (attendance_id, tenant_id, employee_id, attendance_date,
                     attendance_status, check_in_at, check_in_source,
                     break_minutes, late_minutes,
                     early_departure_minutes, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES
                    (gen_random_uuid(), ?, ?::uuid, ?, 'PRESENT', now(), 'HR_MANUAL',
                     0, 0, 0, 1, TRUE, FALSE, ?, ?)
                """, tenantId, employeeId, date, SYSTEM_ACTOR, SYSTEM_ACTOR);
    }

    protected void insertAttendanceStatus(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            LocalDate date,
            String attendanceStatus) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        owner.update("""
                INSERT INTO polar_att.att_records
                    (attendance_id, tenant_id, employee_id, attendance_date,
                     attendance_status, break_minutes, late_minutes,
                     early_departure_minutes, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES
                    (gen_random_uuid(), ?, ?::uuid, ?, ?, 0, 0, 0,
                     1, TRUE, FALSE, ?, ?)
                """,
                tenantId,
                employeeId,
                date,
                attendanceStatus,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
    }

    protected ResponseEntity<JsonNode> lockAttendancePeriod(
            Session session, LocalDate date) {
        Map<String, Object> body = new HashMap<>();
        body.put("year", date.getYear());
        body.put("month", date.getMonthValue());
        return exchange(
                org.springframework.http.HttpMethod.POST,
                "/api/v1/attendance/period-locks",
                body,
                session.token());
    }

    protected record Scenario(
            Session admin,
            Session employee,
            String employeeId,
            String leaveTypeId,
            Session manager,
            String managerEmployeeId) {
    }
}
