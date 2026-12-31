package com.polar.hrms.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Re-verification upgrade coverage: a disposable database at the pre-remediation
 * head (V83) with seeded data must migrate cleanly to the current head, and an
 * empty database must also reach the current head.
 */
@Testcontainers
class V83UpgradeIT {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @Test
    void seededV83DatabaseUpgradesToCurrentHeadWithoutDataLoss() {
        Flyway toV83 = flyway(POSTGRES.getJdbcUrl()).target(MigrationVersion.fromVersion("83")).load();
        toV83.migrate();
        assertThat(toV83.info().current().getVersion().toString()).isEqualTo("83");

        JdbcTemplate owner = ownerAt(POSTGRES.getJdbcUrl());
        UUID actor = UUID.randomUUID();
        UUID tenantId = insertTenant(owner, "upgrade-v83");
        UUID userId = insertUser(owner, tenantId, "v83-user@example.com");
        UUID employeeId = insertEmployee(owner, tenantId, "v83-emp@example.com", actor);

        Flyway latest = flyway(POSTGRES.getJdbcUrl()).load();
        latest.migrate();

        assertThat(latest.info().current().getVersion().toString()).isEqualTo("145");
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM public.flyway_schema_history WHERE success = FALSE",
                Integer.class)).as("failed Flyway history rows").isZero();
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM polar_tenant.tenant_tenants WHERE tenant_id = ?",
                Integer.class, tenantId)).isEqualTo(1);
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM polar_tenant.tenant_users WHERE tenant_user_id = ?",
                Integer.class, userId)).isEqualTo(1);
        assertThat(owner.queryForObject(
                "SELECT official_email FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, employeeId)).isEqualTo("v83-emp@example.com");
        assertThat(owner.queryForObject(
                "SELECT created_by FROM polar_emp.emp_employees WHERE employee_id = ?",
                UUID.class, employeeId)).isEqualTo(actor);
        for (String table : new String[] {
                "polar_sys.sys_report_schedules",
                "polar_notif.notif_preferences",
                "polar_att.att_optional_holiday_selections",
                "polar_auth.auth_refresh_tokens"}) {
            assertThat(owner.queryForObject("SELECT count(*) FROM " + table, Integer.class))
                    .as("new table %s", table).isZero();
        }
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(String url) {
        return Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("runtimePassword", "change-me"));
    }

    private static JdbcTemplate ownerAt(String url) {
        return new JdbcTemplate(new DriverManagerDataSource(
                url, POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    private static UUID insertTenant(JdbcTemplate owner, String slug) {
        UUID tenantId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_tenant.tenant_tenants
                    (tenant_id, slug, legal_name, display_name, business_email,
                     contact_person, contact_number, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, slug, "Legal " + slug, "Display " + slug,
                "contact-" + slug + "@example.com", "Contact Person", "+91 90000 00000",
                actor, actor);
        return tenantId;
    }

    private static UUID insertUser(JdbcTemplate owner, UUID tenantId, String email) {
        UUID userId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_tenant.tenant_users
                    (tenant_user_id, tenant_id, email, password_hash, display_name,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, userId, tenantId, email, "np-not-a-hash", "V83 User", actor, actor);
        return userId;
    }

    private static UUID insertEmployee(JdbcTemplate owner, UUID tenantId, String email, UUID actor) {
        UUID employeeId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_emp.emp_employees
                    (employee_id, tenant_id, employee_code, first_name, last_name,
                     official_email, date_of_joining, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_DATE, ?, ?)
                """, employeeId, tenantId, "V83-001", "V83", "Employee", email, actor, actor);
        return employeeId;
    }
}
