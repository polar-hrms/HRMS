package com.polar.hrms.search;

import com.polar.hrms.lev.LeaveITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M8-05: permission-scoped global search across employees and requests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class GlobalSearchIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void returnsPermittedEmployeesAndRequestsAndDeniesOthers() {
        Session admin = registerAndLogin("globalsearch");
        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "MANAGER", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String reportEmail = "ravi-" + admin.slug() + "@example.com";
        Session report = createTenantUserWithRole(
                POSTGRES, admin, reportEmail, "EMPLOYEE", "Ravi", "Report",
                managerEmployeeId);
        String otherEmail = "omar-" + admin.slug() + "@example.com";
        Session other = createTenantUserWithRole(
                POSTGRES, admin, otherEmail, "EMPLOYEE", "Omar", "Other");

        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(admin, leaveTypeId, new BigDecimal("12.00"), true, null, null);
        LocalDate day = nextWorkingDay();
        assertThat(applyLeave(report, leaveTypeId, day, day, false, null, "Ravi leave")
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applyLeave(other, leaveTypeId, day, day, false, null, "Omar leave")
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Tenant admin finds the permitted employee and leave requests by name.
        ResponseEntity<JsonNode> adminSearch = exchange(HttpMethod.GET,
                "/api/v1/search?q=Ravi", null, admin.token());
        assertThat(adminSearch.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode adminResults = adminSearch.getBody().get("results");
        assertThat(adminResults.valueStream().anyMatch(item ->
                "EMPLOYEE".equals(item.get("type").asString())
                        && item.get("title").asString().contains("Ravi"))).isTrue();
        assertThat(adminResults.valueStream().anyMatch(item ->
                "LEAVE".equals(item.get("type").asString())
                        && "/dashboard/leave/approvals".equals(
                                item.get("deepLink").asString()))).isTrue();

        // Manager sees the report's leave request but not the other employee's.
        ResponseEntity<JsonNode> managerSearch = exchange(HttpMethod.GET,
                "/api/v1/search?q=leave", null, manager.token());
        assertThat(managerSearch.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode managerResults = managerSearch.getBody().get("results");
        assertThat(managerResults.valueStream().anyMatch(item ->
                "LEAVE".equals(item.get("type").asString())
                        && item.get("title").asString().contains("Ravi"))).isTrue();
        assertThat(managerResults.valueStream().noneMatch(item ->
                item.get("title").asString().contains("Omar"))).isTrue();

        // Employee cannot see another employee or their request.
        ResponseEntity<JsonNode> employeeSearch = exchange(HttpMethod.GET,
                "/api/v1/search?q=Omar", null, report.token());
        assertThat(employeeSearch.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode employeeResults = employeeSearch.getBody().get("results");
        assertThat(employeeResults.valueStream().noneMatch(item ->
                item.get("title").asString().contains("Omar"))).isTrue();
        ResponseEntity<JsonNode> employeeOwn = exchange(HttpMethod.GET,
                "/api/v1/search?q=Ravi", null, report.token());
        assertThat(employeeOwn.getBody().get("results").size()).isGreaterThan(0);

        // Another tenant gets zero results, and the query cap is enforced.
        Session otherTenant = registerAndLogin("globalsearch-other");
        ResponseEntity<JsonNode> crossTenant = exchange(HttpMethod.GET,
                "/api/v1/search?q=Ravi", null, otherTenant.token());
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(crossTenant.getBody().get("results").size()).isZero();
        ResponseEntity<JsonNode> tooLong = exchange(HttpMethod.GET,
                "/api/v1/search?q=" + "a".repeat(101), null, admin.token());
        assertThat(tooLong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLong.getBody().get("code").asString())
                .isEqualTo("SEARCH_QUERY_TOO_LONG");
    }

    @Test
    void searchNeverReturnsRowsListEndpointsWouldDeny() {
        Session admin = registerAndLogin("search-parity");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        // Data: two employees, one leave request, one overtime row, one swap.
        String percyEmail = "percy-" + admin.slug() + "@example.com";
        createTenantUserWithRole(POSTGRES, admin, percyEmail, "EMPLOYEE", "Percy", "Parity");
        String percyId = findEmployeeId(admin, percyEmail);
        String samEmail = "sam-" + admin.slug() + "@example.com";
        String samId = createEmployee(admin, samEmail, "Sam", "Swap");
        JsonNode leaveType = createLeaveType(admin, "PL", "Parity Leave", true);
        String leaveTypeId = leaveType.get("leaveTypeId").asString();
        createLeavePolicy(admin, leaveTypeId, new BigDecimal("12.00"), true, null, null);
        LocalDate day = nextWorkingDay();

        // Seeded overtime entry for Percy.
        owner.update("""
                INSERT INTO polar_att.att_overtime_entries
                    (tenant_id, employee_id, attendance_date, ot_minutes, ot_type,
                     created_by, updated_by)
                VALUES (?, ?, ?, 60, 'WEEKDAY', ?, ?)
                """, admin.tenantId(), UUID.fromString(percyId), day, SYSTEM_ACTOR, SYSTEM_ACTOR);
        // Seeded shift, assignments and swap request between Percy and Sam.
        UUID adminUserId = owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                 WHERE tenant_id = ? AND lower(email) = lower(?)
                """, UUID.class, admin.tenantId(), admin.email());
        UUID shiftId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_shift.shift_shifts
                    (shift_id, tenant_id, shift_code, shift_name, start_time, end_time,
                     created_by, updated_by)
                VALUES (?, ?, 'PS1', 'Parity Shift', '09:00', '18:00', ?, ?)
                """, shiftId, admin.tenantId(), SYSTEM_ACTOR, SYSTEM_ACTOR);
        UUID percyAssignment = UUID.randomUUID();
        UUID samAssignment = UUID.randomUUID();
        for (UUID assignment : List.of(percyAssignment, samAssignment)) {
            owner.update("""
                    INSERT INTO polar_shift.shift_assignments
                        (shift_assignment_id, tenant_id, employee_id, shift_id,
                         effective_from, assigned_by, created_by, updated_by)
                    VALUES (?, ?, ?, ?, CURRENT_DATE, ?, ?, ?)
                    """, assignment, admin.tenantId(),
                    assignment.equals(percyAssignment) ? UUID.fromString(percyId)
                            : UUID.fromString(samId),
                    shiftId, adminUserId, SYSTEM_ACTOR, SYSTEM_ACTOR);
        }
        owner.update("""
                INSERT INTO polar_shift.shift_swap_requests
                    (swap_request_id, tenant_id, requester_id, target_employee_id,
                     requester_assignment_id, target_assignment_id, swap_date,
                     reason, request_status, consent_status, created_by, updated_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, CURRENT_DATE + 1,
                        'Parity swap', 'AWAITING_TARGET_CONSENT', 'PENDING', ?, ?)
                """, admin.tenantId(), UUID.fromString(percyId), UUID.fromString(samId),
                percyAssignment, samAssignment, SYSTEM_ACTOR, SYSTEM_ACTOR);

        // 1. EMPLOYEE_WRITE without EMPLOYEE_READ: list denied, search must be empty.
        createRole(admin, "PARITY_WRITER", List.of("EMPLOYEE_WRITE"));
        Session writer = userWithCustomRole(admin, owner, "parity-writer-" + admin.slug()
                + "@example.com", "PARITY_WRITER", "Wren", "Writer");
        assertThat(exchange(HttpMethod.GET, "/api/v1/employees", null, writer.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(search(writer, "Percy").valueStream().noneMatch(item ->
                "EMPLOYEE".equals(item.get("type").asString()))).isTrue();

        // 2. ATTENDANCE_WRITE without ATTENDANCE_READ: overtime list denied.
        createRole(admin, "PARITY_OT", List.of("ATTENDANCE_WRITE"));
        Session otWriter = userWithCustomRole(admin, owner, "parity-ot-" + admin.slug()
                + "@example.com", "PARITY_OT", "Otto", "Overtime");
        assertThat(exchange(HttpMethod.GET, "/api/v1/attendance/overtime", null,
                otWriter.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(search(otWriter, "overtime").valueStream().noneMatch(item ->
                "OVERTIME".equals(item.get("type").asString()))).isTrue();

        // 3. SHIFT_ASSIGNMENT_READ without SHIFT_SWAP_REVIEW/CREATE: swap list denied.
        createRole(admin, "PARITY_SHIFT", List.of("SHIFT_ASSIGNMENT_READ"));
        Session shiftReader = userWithCustomRole(admin, owner, "parity-shift-" + admin.slug()
                + "@example.com", "PARITY_SHIFT", "Shay", "Shift");
        assertThat(exchange(HttpMethod.GET, "/api/v1/shifts/swap", null,
                shiftReader.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(search(shiftReader, "swap").valueStream().noneMatch(item ->
                "SHIFT_SWAP".equals(item.get("type").asString()))).isTrue();

        // 4. LEAVE_REQUEST_SELF_CREATE without SELF_READ: list denied, own request hidden.
        createRole(admin, "PARITY_LEAVE", List.of("LEAVE_REQUEST_SELF_CREATE"));
        Session lea = userWithCustomRole(admin, owner, "parity-lea-" + admin.slug()
                + "@example.com", "PARITY_LEAVE", "Lea", "Leave");
        assertThat(applyLeave(lea, leaveTypeId, day, day, false, null, "Lea leave")
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(exchange(HttpMethod.GET, "/api/v1/leave/requests", null, lea.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(search(lea, "Lea").valueStream().noneMatch(item ->
                "LEAVE".equals(item.get("type").asString()))).isTrue();
    }

    private void createRole(Session admin, String code, List<String> permissions) {
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST, "/api/v1/tenant/roles",
                Map.of("code", code, "name", code, "permissionCodes", permissions),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private Session userWithCustomRole(Session admin, JdbcTemplate owner, String email,
                                       String roleCode, String firstName, String lastName) {
        createTenantUserWithRole(POSTGRES, admin, email, "EMPLOYEE", firstName, lastName);
        UUID userId = owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                 WHERE tenant_id = ? AND lower(email) = lower(?)
                """, UUID.class, admin.tenantId(), email);
        Map<String, Object> body = new HashMap<>();
        body.put("roleCode", roleCode);
        ResponseEntity<JsonNode> assigned = restTemplate.exchange(
                "/api/v1/tenant/users/" + userId + "/role", HttpMethod.PUT,
                new org.springframework.http.HttpEntity<>(body, jsonHeaders(admin.token())),
                JsonNode.class);
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        return login(email);
    }

    private JsonNode search(Session session, String query) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.GET,
                "/api/v1/search?q=" + query, null, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("results");
    }
}
