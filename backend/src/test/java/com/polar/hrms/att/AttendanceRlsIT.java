package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceRlsIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void attendanceTablesUseForcedRowLevelSecurityAndRuntimeCannotBypass() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        List<Map<String, Object>> tables = owner.queryForList("""
                SELECT c.relname, c.relrowsecurity, c.relforcerowsecurity
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'polar_att' AND c.relkind = 'r'
                ORDER BY c.relname
                """);
        assertThat(tables).hasSize(10);
        for (Map<String, Object> table : tables) {
            assertThat(table.get("relrowsecurity")).isEqualTo(true);
            assertThat(table.get("relforcerowsecurity")).isEqualTo(true);
        }

        Boolean bypass = owner.queryForObject(
                "SELECT rolbypassrls FROM pg_roles WHERE rolname = 'polar_runtime'",
                Boolean.class);
        assertThat(bypass).isFalse();

        Integer policies = owner.queryForObject("""
                SELECT count(*) FROM pg_policies
                WHERE schemaname = 'polar_att'
                  AND qual LIKE '%current_setting%'
                  AND with_check IS NOT NULL
                """, Integer.class);
        assertThat(policies).isEqualTo(10);

        Map<String, Integer> permissionCounts = new HashMap<>();
        owner.query("""
                SELECT r.code, count(*) AS permission_count
                FROM polar_iam.iam_role_permissions rp
                JOIN polar_iam.iam_roles r ON r.role_id = rp.role_id
                JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                WHERE r.tenant_id IS NULL
                  AND rp.is_deleted = FALSE
                  AND p.code IN (
                      'ATTENDANCE_SELF_READ',
                      'ATTENDANCE_CHECK_IN',
                      'ATTENDANCE_CHECK_OUT',
                      'ATTENDANCE_READ',
                      'ATTENDANCE_TEAM_READ',
                      'ATTENDANCE_WRITE',
                      'ATTENDANCE_REGULARIZATION_SELF_CREATE',
                      'ATTENDANCE_REGULARIZATION_READ',
                      'ATTENDANCE_REGULARIZATION_REVIEW',
                      'ATTENDANCE_POLICY_READ',
                      'ATTENDANCE_POLICY_WRITE',
                      'ATTENDANCE_HOLIDAY_WRITE',
                      'ATTENDANCE_PERIOD_LOCK_WRITE')
                GROUP BY r.code
                """, resultSet -> {
            permissionCounts.put(
                    resultSet.getString("code"), resultSet.getInt("permission_count"));
        });
        assertThat(permissionCounts)
                .containsEntry("TENANT_ADMIN", 13)
                .containsEntry("HR_ADMIN", 13)
                .containsEntry("MANAGER", 8)
                .containsEntry("EMPLOYEE", 4);
    }

    @Test
    void tenantContextIsolatesAttendanceRowsForRuntimeRole() {
        Session tenantA = registerAndLogin("att-rls-a");
        Session tenantB = registerAndLogin("att-rls-b");
        String employeeA = createEmployee(
                tenantA, "att-rls-a-" + tenantA.slug() + "@example.com", "Rls", "A");
        LocalDate date = LocalDate.now();

        JsonNode record = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeA,
                        "attendanceDate", date.toString(),
                        "status", "ABSENT"),
                tenantA.token()).getBody();
        String attendanceId = record.get("attendanceId").asString();

        assertThat(exchange(
                HttpMethod.POST,
                "/api/v1/attendance/holidays",
                Map.of("holidayDate", date.plusDays(5).toString(), "holidayName", "Tenant A Day"),
                tenantA.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> tenantBList = exchange(
                HttpMethod.GET, "/api/v1/attendance", null, tenantB.token());
        assertThat(tenantBList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantBList.getBody().get("totalElements").asInt()).isZero();

        ResponseEntity<JsonNode> tenantBGet = exchange(
                HttpMethod.GET, "/api/v1/attendance/" + attendanceId, null, tenantB.token());
        assertThat(tenantBGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> tenantBHolidays = exchange(
                HttpMethod.GET, "/api/v1/attendance/holidays", null, tenantB.token());
        assertThat(tenantBHolidays.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantBHolidays.getBody()).isEmpty();

        ResponseEntity<JsonNode> tenantBPolicy = exchange(
                HttpMethod.GET, "/api/v1/attendance/policies/current", null, tenantB.token());
        assertThat(tenantBPolicy.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantBPolicy.getBody().get("policyName").asString())
                .isEqualTo("Default Attendance Policy");

        SingleConnectionDataSource runtimeDataSource = new SingleConnectionDataSource(
                POSTGRES.getJdbcUrl(), RUNTIME_USERNAME, RUNTIME_PASSWORD, true);
        try {
            JdbcTemplate runtime = new JdbcTemplate(runtimeDataSource);
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_records", Integer.class)).isZero();
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_holidays", Integer.class)).isZero();
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_policies", Integer.class)).isZero();

            runtime.queryForObject(
                    "SELECT set_config('app.tenant_id', ?, false)",
                    String.class,
                    tenantA.tenantId().toString());
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_records", Integer.class)).isEqualTo(1);
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_holidays", Integer.class)).isEqualTo(1);
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_policies", Integer.class)).isEqualTo(1);

            runtime.queryForObject(
                    "SELECT set_config('app.tenant_id', '', false)", String.class);
            assertThat(runtime.queryForObject(
                    "SELECT count(*) FROM polar_att.att_records", Integer.class)).isZero();
        } finally {
            runtimeDataSource.destroy();
        }
    }

    @Test
    void compositeForeignKeysRejectCrossTenantAttendance() {
        Session tenantA = registerAndLogin("att-fk-a");
        Session tenantB = registerAndLogin("att-fk-b");
        String employeeA = createEmployee(
                tenantA, "att-fk-a-" + tenantA.slug() + "@example.com", "Cross", "Tenant");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantUserB = owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, UUID.class, tenantB.tenantId(), tenantB.email());

        assertThatThrownBy(() -> owner.update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status,
                     created_by, updated_by)
                VALUES (?, ?, ?, 'ABSENT', ?, ?)
                """,
                tenantB.tenantId(),
                UUID.fromString(employeeA),
                LocalDate.now().minusDays(3),
                tenantUserB,
                tenantUserB))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void attendanceHistoryIsAppendOnly() {
        Session admin = registerAndLogin("att-history");
        String employeeId = createEmployee(
                admin, "att-history-" + admin.slug() + "@example.com", "History", "Only");
        JsonNode record = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", LocalDate.now().toString(),
                        "status", "ABSENT"),
                admin.token()).getBody();

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID historyId = owner.queryForObject("""
                SELECT attendance_history_id FROM polar_att.att_attendance_history
                WHERE attendance_id = ?
                """, UUID.class, UUID.fromString(record.get("attendanceId").asString()));

        assertThatThrownBy(() -> owner.update(
                "UPDATE polar_att.att_attendance_history SET remarks = 'tampered' "
                        + "WHERE attendance_history_id = ?", historyId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        assertThatThrownBy(() -> owner.update(
                "DELETE FROM polar_att.att_attendance_history "
                        + "WHERE attendance_history_id = ?", historyId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void everyTenantReceivesADefaultAttendancePolicy() {
        Session tenant = registerAndLogin("att-default-policy");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        Map<String, Object> policy = owner.queryForMap("""
                SELECT policy_name, standard_start_time, standard_end_time,
                       grace_period_minutes, half_day_minimum_minutes,
                       full_day_minimum_minutes, weekly_off_days,
                       max_regularization_days_back
                FROM polar_att.att_policies
                WHERE tenant_id = ?
                """, tenant.tenantId());
        assertThat(policy.get("policy_name")).isEqualTo("Default Attendance Policy");
        assertThat(policy.get("standard_start_time").toString()).isEqualTo("09:00:00");
        assertThat(policy.get("standard_end_time").toString()).isEqualTo("18:00:00");
        assertThat(((Number) policy.get("grace_period_minutes")).intValue()).isEqualTo(10);
        assertThat(((Number) policy.get("half_day_minimum_minutes")).intValue()).isEqualTo(240);
        assertThat(((Number) policy.get("full_day_minimum_minutes")).intValue()).isEqualTo(480);
        assertThat(((Number) policy.get("max_regularization_days_back")).intValue())
                .isEqualTo(30);
    }
}
