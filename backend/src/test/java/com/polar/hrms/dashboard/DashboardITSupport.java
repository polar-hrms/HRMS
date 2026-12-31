package com.polar.hrms.dashboard;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.lev.LeaveITSupport;
import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.support.PlatformAuthTestHelper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared HTTP and SQL helpers for the Phase 8 dashboard integration tests.
 * Session, employee, shift, leave-type, and leave-policy helpers are inherited
 * from the Phase 6/7 support classes.
 */
public abstract class DashboardITSupport extends LeaveITSupport {

    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder(4);

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    protected EntityManagerFactory entityManagerFactory;

    protected abstract PostgreSQLContainer<?> postgresContainer();

    /**
     * Runs a dashboard endpoint with Hibernate statistics enabled and returns
     * the number of prepared statements the request executed.
     */
    protected long dashboardQueryCount(Session session, String path) {
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
        ResponseEntity<JsonNode> response = dashboard(session, path);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return stats.getPrepareStatementCount();
    }

    /**
     * Moves the tenant into a timezone whose current local wall-clock time
     * satisfies the predicate, so overnight-tail assertions are deterministic.
     */
    protected ZoneId switchTimezone(Session admin, java.util.function.Predicate<LocalTime> predicate) {
        ZoneId zone = ZoneId.getAvailableZoneIds().stream()
                .map(ZoneId::of)
                .filter(candidate -> predicate.test(LocalTime.now(candidate)))
                .findFirst()
                .orElseThrow();
        JsonNode profile = exchange(
                HttpMethod.GET, "/api/v1/org/profile", null, admin.token()).getBody();
        Map<String, Object> update = new HashMap<>();
        profile.propertyNames().forEach(field -> {
            if (!profile.get(field).isNull()) {
                update.put(field, profile.get(field).asString());
            }
        });
        update.put("timezone", zone.getId());
        assertThat(exchange(
                HttpMethod.PUT, "/api/v1/org/profile", update, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        return zone;
    }

    protected ResponseEntity<JsonNode> dashboard(Session session, String path) {
        return exchange(HttpMethod.GET, "/api/v1/dashboard/" + path, null, session.token());
    }

    protected JsonNode adminDashboard(Session session) {
        ResponseEntity<JsonNode> response = dashboard(session, "admin");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected JsonNode managerDashboard(Session session) {
        ResponseEntity<JsonNode> response = dashboard(session, "manager");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected JsonNode employeeDashboard(Session session) {
        ResponseEntity<JsonNode> response = dashboard(session, "employee");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }

    protected String platformStepUpToken() {
        return PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword);
    }

    protected ResponseEntity<JsonNode> platformExchange(
            HttpMethod method, String path, Object body, String token) {
        HttpHeaders headers = jsonHeaders(token);
        if (PlatformRoles.stepUpRequired(method.name(), path)) {
            headers.set("X-Step-Up-Token", platformStepUpToken());
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    protected Session platformSession() {
        return new Session(
                platformAdminToken(),
                null,
                "platform.admin@polar.local",
                null,
                null);
    }

    protected JsonNode createHoliday(Session session, LocalDate date, String name) {
        return createHoliday(session, date, name, null);
    }

    protected JsonNode createHoliday(
            Session session, LocalDate date, String name, String workLocationId) {
        Map<String, Object> body = new HashMap<>();
        body.put("holidayDate", date.toString());
        body.put("holidayName", name);
        if (workLocationId != null) {
            body.put("applicableWorkLocationId", workLocationId);
        }
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/attendance/holidays", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    protected String createBranch(Session session, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", code, "branchName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("branchId").asString();
    }

    protected String createWorkLocation(
            Session session, String branchId, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/org/work-locations",
                Map.of(
                        "branchId", branchId,
                        "workLocationCode", code,
                        "workLocationName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("workLocationId").asString();
    }

    protected void setTenantStatus(UUID tenantId, int status) {
        ownerJdbcTemplate(postgresContainer()).update("""
                UPDATE polar_tenant.tenant_tenants
                SET status = ?, is_active = ?, updated_at = now()
                WHERE tenant_id = ?
                """, status, status == 1, tenantId);
    }

    protected long tenantCountByStatus(int status) {
        return ownerJdbcTemplate(postgresContainer()).queryForObject("""
                SELECT COUNT(*) FROM polar_tenant.tenant_tenants
                WHERE is_deleted = FALSE AND status = ?
                """, Long.class, status);
    }

    protected void updateEmploymentStatus(
            Session session, String employeeId, String status) {
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", status),
                session.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    protected boolean isJsonNull(JsonNode node) {
        return node == null || node.isNull();
    }

    protected long totalTenantCount() {
        return ownerJdbcTemplate(postgresContainer()).queryForObject(
                "SELECT COUNT(*) FROM polar_tenant.tenant_tenants WHERE is_deleted = FALSE",
                Long.class);
    }

    protected ResponseEntity<JsonNode> initializeLeaveBalances(Session session, int year) {
        return exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/initialize",
                Map.of("year", year),
                session.token());
    }

    /**
     * Creates a tenant user whose authority comes from a tenant-scoped role
     * holding exactly the supplied permission codes. Used to prove server-side
     * section gating instead of relying on a seeded role mix.
     */
    protected Session createTenantUserWithPermissions(
            Session admin,
            String email,
            List<String> permissions,
            String firstName,
            String lastName) {
        UUID tenantUserId = insertTenantUser(admin, email, firstName, lastName);
        UUID roleId = UUID.randomUUID();
        JdbcTemplate owner = ownerJdbcTemplate(postgresContainer());
        owner.update("""
                INSERT INTO polar_iam.iam_roles
                    (role_id, tenant_id, code, name, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                roleId,
                admin.tenantId(),
                "DASH_" + roleId.toString().substring(0, 8),
                "Dashboard test role",
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
        for (String permission : permissions) {
            owner.update("""
                    INSERT INTO polar_iam.iam_role_permissions
                        (role_id, permission_id, created_by, updated_by)
                    SELECT ?, permission_id, ?, ?
                    FROM polar_iam.iam_permissions
                    WHERE code = ? AND is_deleted = FALSE
                    """,
                    roleId, SYSTEM_ACTOR, SYSTEM_ACTOR, permission);
        }
        owner.update("""
                INSERT INTO polar_iam.iam_user_role_assignments
                    (user_role_assignment_id, tenant_id, tenant_user_id, role_id,
                     created_by, updated_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """,
                admin.tenantId(),
                tenantUserId,
                roleId,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
        createEmployee(admin, email, firstName, lastName);
        return login(email);
    }

    /**
     * Creates a tenant user with a role but no linked employee row, for the
     * {@code canLink:false} path.
     */
    protected Session createTenantUserWithoutEmployee(
            Session admin, String email, String roleCode, String firstName, String lastName) {
        UUID tenantUserId = insertTenantUser(admin, email, firstName, lastName);
        JdbcTemplate owner = ownerJdbcTemplate(postgresContainer());
        UUID roleId = owner.queryForObject("""
                SELECT role_id FROM polar_iam.iam_roles
                WHERE code = ? AND tenant_id IS NULL
                """, UUID.class, roleCode);
        owner.update("""
                INSERT INTO polar_iam.iam_user_role_assignments
                    (user_role_assignment_id, tenant_id, tenant_user_id, role_id,
                     created_by, updated_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """,
                admin.tenantId(),
                tenantUserId,
                roleId,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
        return login(email);
    }

    private UUID insertTenantUser(
            Session admin, String email, String firstName, String lastName) {
        JdbcTemplate owner = ownerJdbcTemplate(postgresContainer());
        UUID tenantUserId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_tenant.tenant_users
                    (tenant_user_id, tenant_id, email, password_hash, display_name,
                     is_tenant_admin, email_verified, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, FALSE, TRUE, 1, TRUE, FALSE, ?, ?)
                """,
                tenantUserId,
                admin.tenantId(),
                email,
                PASSWORD_ENCODER.encode(PASSWORD),
                firstName + " " + lastName,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
        return tenantUserId;
    }

    protected void insertRegularization(
            Session admin, String employeeId, LocalDate date) {
        JdbcTemplate owner = ownerJdbcTemplate(postgresContainer());
        owner.update("""
                INSERT INTO polar_att.att_regularization_requests
                    (regularization_request_id, tenant_id, employee_id, attendance_date,
                     requested_check_in_at, request_status, reason,
                     status, is_active, is_deleted, created_by, updated_by)
                VALUES
                    (gen_random_uuid(), ?, ?::uuid, ?, now(), 'PENDING', 'Dashboard test',
                     1, TRUE, FALSE, ?, ?)
                """,
                admin.tenantId(),
                employeeId,
                date,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);
    }

    /**
     * Inserts a presence status (PRESENT, HALF_DAY, WORK_FROM_HOME) with the
     * check-in stamp required by {@code ck_att_records_status_times}.
     */
    protected void insertAttendancePresence(
            PostgreSQLContainer<?> postgres,
            UUID tenantId,
            String employeeId,
            LocalDate date,
            String status) {
        ownerJdbcTemplate(postgres).update("""
                INSERT INTO polar_att.att_records
                    (attendance_id, tenant_id, employee_id, attendance_date,
                     attendance_status, check_in_at, check_in_source,
                     break_minutes, late_minutes,
                     early_departure_minutes, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES
                    (gen_random_uuid(), ?, ?::uuid, ?, ?, now(), 'HR_MANUAL',
                     0, 0, 0, 1, TRUE, FALSE, ?, ?)
                """, tenantId, employeeId, date, status, SYSTEM_ACTOR, SYSTEM_ACTOR);
    }

    protected long attendanceCount(UUID tenantId, LocalDate date, String status) {
        return ownerJdbcTemplate(postgresContainer()).queryForObject("""
                SELECT COUNT(*) FROM polar_att.att_records
                WHERE tenant_id = ? AND attendance_date = ?
                  AND attendance_status = ? AND is_deleted = FALSE
                """, Long.class, tenantId, date, status);
    }

    protected long pendingLeaveCount(UUID tenantId) {
        return ownerJdbcTemplate(postgresContainer()).queryForObject("""
                SELECT COUNT(*) FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? AND request_status = 'PENDING'
                  AND is_deleted = FALSE
                """, Long.class, tenantId);
    }

    protected long employeesOnLeaveTodayCount(UUID tenantId, LocalDate date) {
        return ownerJdbcTemplate(postgresContainer()).queryForObject("""
                SELECT COUNT(DISTINCT employee_id) FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? AND request_status = 'APPROVED'
                  AND start_date <= ? AND end_date >= ? AND is_deleted = FALSE
                """, Long.class, tenantId, date, date);
    }

    protected long approvedLeaveReviewedInMonthCount(
            UUID tenantId, LocalDate date, String timezone) {
        return ownerJdbcTemplate(postgresContainer()).queryForObject("""
                SELECT COUNT(*) FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? AND request_status = 'APPROVED'
                  AND is_deleted = FALSE
                  AND reviewed_at >= (date_trunc('month', ?::date)::timestamp AT TIME ZONE ?)
                  AND reviewed_at < ((date_trunc('month', ?::date) + interval '1 month')::timestamp
                                      AT TIME ZONE ?)
                """, Long.class, tenantId, date, timezone, date, timezone);
    }
}
