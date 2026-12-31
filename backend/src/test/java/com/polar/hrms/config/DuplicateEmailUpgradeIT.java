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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class DuplicateEmailUpgradeIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @Test
    void duplicateActiveEmailsFailWithActionableMessageAndUpgradeAfterResolution() {
        Flyway toV78 = flyway().target(MigrationVersion.fromVersion("78")).load();
        toV78.migrate();

        JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        UUID firstTenant = insertTenant(owner, "duplicate-a");
        UUID secondTenant = insertTenant(owner, "duplicate-b");
        insertUser(owner, firstTenant, "shared-upgrade@example.com");
        UUID duplicateUserId = insertUser(owner, secondTenant, "SHARED-UPGRADE@example.com");

        Flyway latest = flyway().load();
        assertThatThrownBy(latest::migrate)
                .hasStackTraceContaining("duplicate active tenant user email")
                .hasStackTraceContaining("docs/OPERATIONS.md");

        owner.update("UPDATE polar_tenant.tenant_users SET email = ? WHERE tenant_user_id = ?",
                "resolved-" + duplicateUserId + "@example.com", duplicateUserId);
        try {
            latest.migrate();
        } catch (RuntimeException firstAttempt) {
            latest.repair();
            latest.migrate();
        }
        assertThat(latest.info().current().getVersion().toString()).isEqualTo("145");
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("runtimePassword", "change-me"));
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
                """, userId, tenantId, email, "np-not-a-hash", "Duplicate User", actor, actor);
        return userId;
    }
}
