package com.polar.hrms.tenant;

import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the tenant-isolation invariant for every tenant-owned table found
 * through {@code information_schema} at test time.
 *
 * <p>Each table must have RLS enabled and forced and at least one policy.
 * Tables that contain data created by the two canary tenants are additionally
 * queried as the runtime role with tenant A's setting: tenant B's rows and
 * rows visible without any tenant setting must be zero. Adding a tenant table
 * without RLS fails here even if no other test touches it.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TenantIsolationSweepIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void everyTenantScopedTableHasForcedRlsAndAPolicy() throws Exception {
        Session first = registerAndLogin("sweep-a");
        Session second = registerAndLogin("sweep-b");
        createEmployee(first, "sweep-a-" + first.slug() + "@example.com", "Ann", "A");
        createEmployee(second, "sweep-b-" + second.slug() + "@example.com", "Bob", "B");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        List<Map<String, Object>> tables = owner.queryForList("""
                SELECT c.relname AS table_name,
                       n.nspname AS schema_name,
                       c.relrowsecurity AS rls_enabled,
                       c.relforcerowsecurity AS rls_forced
                FROM information_schema.columns col
                JOIN pg_namespace n ON n.nspname = col.table_schema
                JOIN pg_class c ON c.relname = col.table_name
                                AND c.relnamespace = n.oid
                WHERE col.column_name = 'tenant_id'
                  AND col.is_nullable = 'NO'
                  AND col.table_schema LIKE 'polar\\_%'
                  -- The root tenant registry is keyed by tenant_id but is
                  -- accessed by the platform, not inside a tenant session.
                  AND NOT (n.nspname = 'polar_tenant' AND c.relname = 'tenant_tenants')
                ORDER BY n.nspname, c.relname
                """);

        assertThat(tables).isNotEmpty();
        int crossChecked = 0;

        try (Connection runtime = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), RUNTIME_USERNAME, RUNTIME_PASSWORD)) {
            runtime.setAutoCommit(false);
            try {
                for (Map<String, Object> table : tables) {
                    String schema = (String) table.get("schema_name");
                    String name = (String) table.get("table_name");
                    assertThat((Boolean) table.get("rls_enabled"))
                            .as("%s.%s must enable RLS", schema, name)
                            .isTrue();
                    assertThat((Boolean) table.get("rls_forced"))
                            .as("%s.%s must force RLS", schema, name)
                            .isTrue();

                    Long policies = owner.queryForObject(
                            "SELECT count(*) FROM pg_policies WHERE schemaname = ? AND tablename = ?",
                            Long.class, schema, name);
                    assertThat(policies)
                            .as("%s.%s must define at least one policy", schema, name)
                            .isGreaterThan(0);

                    long total = owner.queryForObject(
                            "SELECT count(*) FROM " + schema + "." + name, Long.class);
                    if (total == 0) {
                        continue;
                    }
                    crossChecked++;

                    long firstCount = owner.queryForObject(
                            "SELECT count(*) FROM " + schema + "." + name
                                    + " WHERE tenant_id = ?::uuid",
                            Long.class, first.tenantId());
                    long secondCount = owner.queryForObject(
                            "SELECT count(*) FROM " + schema + "." + name
                                    + " WHERE tenant_id = ?::uuid",
                            Long.class, second.tenantId());

                    setTenant(runtime, first.tenantId());
                    assertThat(count(runtime, "SELECT count(*) FROM " + schema + "." + name))
                            .as("%s.%s must expose only tenant A rows", schema, name)
                            .isEqualTo(firstCount);
                    assertThat(count(runtime, "SELECT count(*) FROM " + schema + "." + name
                            + " WHERE tenant_id = ?::uuid", second.tenantId()))
                            .as("%s.%s must expose zero tenant B rows", schema, name)
                            .isZero();

                    setTenant(runtime, null);
                    assertThat(count(runtime, "SELECT count(*) FROM " + schema + "." + name))
                            .as("%s.%s must expose no rows without a tenant setting", schema, name)
                            .isZero();
                }
            } finally {
                runtime.rollback();
            }
        }

        assertThat(crossChecked)
                .as("at least one seeded table must exercise the cross-tenant read")
                .isGreaterThan(0);
    }

    private void setTenant(Connection connection, UUID tenantId) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SELECT set_config('app.tenant_id', '"
                    + (tenantId == null ? "" : tenantId) + "', true)");
        }
    }

    private long count(Connection connection, String sql, Object... args) throws Exception {
        try (var query = connection.prepareStatement(sql)) {
            for (int index = 0; index < args.length; index++) {
                query.setObject(index + 1, args[index]);
            }
            try (ResultSet result = query.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }
}
