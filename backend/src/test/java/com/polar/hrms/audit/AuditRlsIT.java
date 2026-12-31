package com.polar.hrms.audit;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditRlsIT extends Phase9ITSupport {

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
    void auditRowsAreInvisibleWithoutTenantContextAndScopedWhenSet() throws Exception {
        Session first = registerAndLogin("audit-rls-a");
        Session second = registerAndLogin("audit-rls-b");
        createEmployee(first, "audit-rls-a-" + first.slug() + "@example.com", "Ann", "A");
        createEmployee(second, "audit-rls-b-" + second.slug() + "@example.com", "Bob", "B");

        ownerJdbcTemplate(POSTGRES).update("""
                INSERT INTO polar_audit.audit_events
                    (audit_id, tenant_id, actor_type, action, entity_type, entity_id)
                VALUES (gen_random_uuid(), NULL, 'SYSTEM', 'TENANT_CREATED', 'TENANT',
                        gen_random_uuid())
                """);

        long firstExpected = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ?::uuid",
                Long.class, first.tenantId());
        long secondExpected = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ?::uuid",
                Long.class, second.tenantId());
        assertThat(firstExpected).isGreaterThan(0);
        assertThat(secondExpected).isGreaterThan(0);

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), RUNTIME_USERNAME, RUNTIME_PASSWORD)) {
            connection.setAutoCommit(false);

            assertThat(countVisible(connection, null)).isZero();
            assertThat(countVisible(connection, first.tenantId())).isEqualTo(firstExpected);
            assertThat(countVisible(connection, second.tenantId())).isEqualTo(secondExpected);
            // The tenant policy must not OR in platform rows: a tenant session
            // sees zero tenant_id IS NULL rows even without a query filter (V27).
            assertThat(countPlatformVisible(connection, first.tenantId())).isZero();
            assertThat(countPlatformVisible(connection, second.tenantId())).isZero();

            connection.rollback();
        }
    }

    private long countPlatformVisible(Connection connection, java.util.UUID tenantId)
            throws Exception {
        try (PreparedStatement setting = connection.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            setting.setString(1, tenantId == null ? "" : tenantId.toString());
            setting.execute();
        }
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id IS NULL");
             ResultSet result = query.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }

    private long countVisible(Connection connection, java.util.UUID tenantId) throws Exception {
        try (PreparedStatement setting = connection.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            setting.setString(1, tenantId == null ? "" : tenantId.toString());
            setting.execute();
        }
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id IS NOT NULL");
             ResultSet result = query.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }
}
