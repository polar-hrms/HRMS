package com.polar.hrms.shift;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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
class ShiftRlsIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void shiftTablesUseForcedRowLevelSecurityAndRuntimeCannotBypass() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        List<Map<String, Object>> tables = owner.queryForList("""
                SELECT c.relname, c.relrowsecurity, c.relforcerowsecurity
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'polar_shift' AND c.relkind = 'r'
                ORDER BY c.relname
                """);
        // shifts, working days, assignments, rotation patterns/assignments,
        // swap requests, swap consent history (V86)
        assertThat(tables).hasSize(7);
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
                WHERE schemaname = 'polar_shift'
                  AND qual LIKE '%current_setting%'
                  AND with_check IS NOT NULL
                """, Integer.class);
        assertThat(policies).isEqualTo(7);

        Boolean btreeGist = owner.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'btree_gist')",
                Boolean.class);
        assertThat(btreeGist).isTrue();

        Integer exclusionConstraints = owner.queryForObject("""
                SELECT count(*) FROM pg_constraint
                WHERE conname = 'ex_shift_assignments_no_overlap'
                  AND contype = 'x'
                """, Integer.class);
        assertThat(exclusionConstraints).isEqualTo(1);
    }

    @Test
    void tenantContextIsolatesShiftRowsForRuntimeRole() {
        Session tenantA = registerAndLogin("rls-a");
        JsonNode shift = createShift(
                tenantA, "SECRET", "Secret Shift", "09:00:00", "18:00:00", List.of(1, 2, 3));
        String shiftId = shift.get("shiftId").asString();
        Session tenantB = registerAndLogin("rls-b");

        ResponseEntity<JsonNode> tenantBList = exchange(
                HttpMethod.GET, "/api/v1/shifts", null, tenantB.token());
        assertThat(tenantBList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantBList.getBody().get("totalElements").asInt()).isZero();

        ResponseEntity<JsonNode> crossTenantGet = exchange(
                HttpMethod.GET, "/api/v1/shifts/" + shiftId, null, tenantB.token());
        assertThat(crossTenantGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        SingleConnectionDataSource runtimeDataSource = new SingleConnectionDataSource(
                POSTGRES.getJdbcUrl(), RUNTIME_USERNAME, RUNTIME_PASSWORD, true);
        try {
            JdbcTemplate runtime = new JdbcTemplate(runtimeDataSource);
            Integer withoutContext = runtime.queryForObject(
                    "SELECT count(*) FROM polar_shift.shift_shifts", Integer.class);
            assertThat(withoutContext).isZero();

            runtime.queryForObject(
                    "SELECT set_config('app.tenant_id', ?, false)",
                    String.class,
                    tenantA.tenantId().toString());
            Integer withContext = runtime.queryForObject(
                    "SELECT count(*) FROM polar_shift.shift_shifts", Integer.class);
            assertThat(withContext).isEqualTo(1);

            runtime.queryForObject(
                    "SELECT set_config('app.tenant_id', '', false)", String.class);
            Integer cleared = runtime.queryForObject(
                    "SELECT count(*) FROM polar_shift.shift_shifts", Integer.class);
            assertThat(cleared).isZero();
        } finally {
            runtimeDataSource.destroy();
        }
    }

    @Test
    void compositeForeignKeysRejectCrossTenantAssignments() {
        Session tenantA = registerAndLogin("fk-a");
        Session tenantB = registerAndLogin("fk-b");
        String employeeA = createEmployee(tenantA, tenantA.email(), "Cross", "Tenant");
        JsonNode shiftA = createShift(
                tenantA, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3));
        String shiftAId = shiftA.get("shiftId").asString();

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantUserB = owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, UUID.class, tenantB.tenantId(), tenantB.email());

        assertThatThrownBy(() -> owner.update("""
                INSERT INTO polar_shift.shift_assignments
                    (tenant_id, employee_id, shift_id, effective_from,
                     assigned_by, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                tenantB.tenantId(),
                UUID.fromString(employeeA),
                UUID.fromString(shiftAId),
                LocalDate.now(),
                tenantUserB,
                tenantUserB,
                tenantUserB))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shiftPermissionsAreSeededForTenantRoles() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Integer> counts = new HashMap<>();
        owner.query("""
                SELECT r.code, count(*) AS permission_count
                FROM polar_iam.iam_role_permissions rp
                JOIN polar_iam.iam_roles r ON r.role_id = rp.role_id
                JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                WHERE r.tenant_id IS NULL
                  AND rp.is_deleted = FALSE
                  AND p.code IN (
                      'SHIFT_READ',
                      'SHIFT_WRITE',
                      'SHIFT_ASSIGNMENT_READ',
                      'SHIFT_ASSIGNMENT_WRITE',
                      'SHIFT_SELF_READ')
                GROUP BY r.code
                """, resultSet -> {
            counts.put(resultSet.getString("code"), resultSet.getInt("permission_count"));
        });

        assertThat(counts)
                .containsEntry("TENANT_ADMIN", 5)
                .containsEntry("HR_ADMIN", 5)
                .containsEntry("MANAGER", 2)
                .containsEntry("EMPLOYEE", 1);
    }
}
