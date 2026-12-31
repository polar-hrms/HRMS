package com.polar.hrms.lev;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveRlsIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private JdbcTemplate runtimeJdbc() {
        org.springframework.jdbc.datasource.SingleConnectionDataSource dataSource =
                new org.springframework.jdbc.datasource.SingleConnectionDataSource(
                        POSTGRES.getJdbcUrl(),
                        RUNTIME_USERNAME,
                        RUNTIME_PASSWORD,
                        true);
        return new JdbcTemplate(dataSource);
    }

    @Test
    void leaveDataIsIsolatedAcrossTenants() {
        Scenario first = setupScenario(POSTGRES, "rls-a", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                first.employee(),
                first.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Tenant A request");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Session second = registerAndLogin("rls-b");

        ResponseEntity<JsonNode> types = exchange(
                HttpMethod.GET, "/api/v1/leave/types", null, second.token());
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET, "/api/v1/leave/policies", null, second.token());
        ResponseEntity<JsonNode> requests = exchange(
                HttpMethod.GET, "/api/v1/leave/requests", null, second.token());
        ResponseEntity<JsonNode> crossTenantRead = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId(applied),
                null,
                second.token());

        assertThat(types.getBody()).isEmpty();
        assertThat(policies.getBody()).isEmpty();
        assertThat(requests.getBody().get("content")).isEmpty();
        assertThat(crossTenantRead.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void runtimeRoleIsFilteredByTenantContext() {
        Scenario scenario = setupScenario(POSTGRES, "rls-runtime", true);
        JdbcTemplate runtime = runtimeJdbc();

        Integer withoutTenant = runtime.queryForObject(
                "SELECT count(*) FROM polar_lev.lev_leave_types", Integer.class);
        assertThat(withoutTenant).isZero();

        runtime.execute("SET app.tenant_id = '" + scenario.admin().tenantId() + "'");
        Integer ownTenant = runtime.queryForObject(
                "SELECT count(*) FROM polar_lev.lev_leave_types", Integer.class);
        assertThat(ownTenant).isEqualTo(1);

        runtime.execute("SET app.tenant_id = '"
                + java.util.UUID.randomUUID() + "'");
        Integer otherTenant = runtime.queryForObject(
                "SELECT count(*) FROM polar_lev.lev_leave_types", Integer.class);
        assertThat(otherTenant).isZero();
    }

    @Test
    void rlsIsEnabledAndForcedOnLeaveTables() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        List<String> tables = List.of(
                "lev_leave_types",
                "lev_leave_policies",
                "lev_leave_requests",
                "lev_leave_balances",
                "lev_leave_ledger",
                "lev_leave_approvals");

        for (String table : tables) {
            List<String> flags = owner.queryForList("""
                    SELECT c.relrowsecurity::text || ':' || c.relforcerowsecurity::text
                    FROM pg_class c
                    JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = 'polar_lev' AND c.relname = ?
                    """, String.class, table);
            assertThat(flags).as(table).containsExactly("true:true");
        }

        Boolean bypass = owner.queryForObject(
                "SELECT rolbypassrls FROM pg_roles WHERE rolname = 'polar_runtime'",
                Boolean.class);
        assertThat(bypass).isFalse();
    }

    @Test
    void leavePermissionsAreSeededForEachRole() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        List<String> codes = owner.queryForList("""
                SELECT code FROM polar_iam.iam_permissions
                WHERE code LIKE 'LEAVE_%' AND is_deleted = FALSE
                ORDER BY code
                """, String.class);
        assertThat(codes).contains(
                "LEAVE_TYPE_READ",
                "LEAVE_TYPE_WRITE",
                "LEAVE_POLICY_READ",
                "LEAVE_POLICY_WRITE",
                "LEAVE_REQUEST_SELF_CREATE",
                "LEAVE_REQUEST_SELF_READ",
                "LEAVE_REQUEST_READ",
                "LEAVE_REQUEST_READ_TEAM",
                "LEAVE_REQUEST_APPROVE",
                "LEAVE_BALANCE_SELF_READ",
                "LEAVE_BALANCE_READ",
                "LEAVE_BALANCE_READ_TEAM",
                "LEAVE_BALANCE_ADJUST",
                "LEAVE_BALANCE_INITIALIZE");
        assertThat(codes).doesNotHaveDuplicates();

        Integer employeeCount = owner.queryForObject("""
                SELECT count(*)
                FROM polar_iam.iam_role_permissions rp
                JOIN polar_iam.iam_roles r ON r.role_id = rp.role_id
                JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                WHERE r.code = 'EMPLOYEE' AND r.tenant_id IS NULL
                  AND p.code IN (
                      'LEAVE_TYPE_READ',
                      'LEAVE_POLICY_READ',
                      'LEAVE_REQUEST_SELF_CREATE',
                      'LEAVE_REQUEST_SELF_READ',
                      'LEAVE_BALANCE_SELF_READ')
                  AND rp.is_deleted = FALSE
                """, Integer.class);
        Integer managerCount = owner.queryForObject("""
                SELECT count(*)
                FROM polar_iam.iam_role_permissions rp
                JOIN polar_iam.iam_roles r ON r.role_id = rp.role_id
                JOIN polar_iam.iam_permissions p ON p.permission_id = rp.permission_id
                WHERE r.code = 'MANAGER' AND r.tenant_id IS NULL
                  AND p.code IN (
                      'LEAVE_TYPE_READ',
                      'LEAVE_POLICY_READ',
                      'LEAVE_REQUEST_SELF_CREATE',
                      'LEAVE_REQUEST_SELF_READ',
                      'LEAVE_REQUEST_READ_TEAM',
                      'LEAVE_REQUEST_APPROVE',
                      'LEAVE_BALANCE_SELF_READ',
                      'LEAVE_BALANCE_READ_TEAM')
                  AND rp.is_deleted = FALSE
                """, Integer.class);

        assertThat(employeeCount).isEqualTo(5);
        assertThat(managerCount).isEqualTo(8);
    }
}
