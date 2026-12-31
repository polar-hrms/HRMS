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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Upgrade coverage for the earlier V142 that databases already applied before
 * the billing audit actions and refund unique key were added. The database is
 * first migrated only up to V142 (the earlier checksum), then upgraded to the
 * latest head without editing an applied migration.
 */
@Testcontainers
class V142EarlierUpgradeIT {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @Test
    void earlierV142DatabaseUpgradesToHeadWithDataAndNewConstraints() {
        Flyway toV142 = flyway().target(MigrationVersion.fromVersion("142")).load();
        toV142.migrate();

        JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        assertThat(toV142.info().current().getVersion().toString()).isEqualTo("142");

        String beforeConstraint = auditActionConstraint(owner);
        assertThat(beforeConstraint)
                .contains("BILLING_ORDER_CREATED")
                .doesNotContain("BILLING_PRICE_CHANGE_NOTICE")
                .doesNotContain("COMPLIANCE_REVIEW_SIGNED");
        assertThat(indexCount(owner)).isZero();

        // Existing audit data from the earlier V142 schema.
        owner.update("""
                INSERT INTO polar_audit.audit_events (tenant_id, actor_type, action, entity_type)
                VALUES (NULL, 'SYSTEM', 'BILLING_ORDER_CREATED', 'EARLIER_V142_TEST')
                """);

        Flyway latest = flyway().load();
        latest.migrate();

        assertThat(latest.info().current().getVersion().toString()).isEqualTo("145");
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM public.flyway_schema_history WHERE success = FALSE",
                Integer.class)).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action = 'BILLING_ORDER_CREATED' AND entity_type = 'EARLIER_V142_TEST'
                """, Integer.class)).isEqualTo(1);
        String afterConstraint = auditActionConstraint(owner);
        assertThat(afterConstraint)
                .contains("BILLING_ORDER_CREATED")
                .contains("BILLING_PRICE_CHANGE_NOTICE")
                .contains("COMPLIANCE_REVIEW_SIGNED")
                .contains("BILLING_RECONCILE_JOB_MARKER".replace("_JOB_MARKER", ""));
        assertThat(indexCount(owner)).isEqualTo(1);
        String indexDef = owner.queryForObject("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = 'polar_billing'
                  AND indexname = 'uq_billing_credit_notes_gateway_refund'
                """, String.class);
        assertThat(indexDef).contains("UNIQUE").contains("gateway_refund_id");

        owner.update("""
                INSERT INTO polar_audit.audit_events (tenant_id, actor_type, action, entity_type)
                VALUES (NULL, 'SYSTEM', 'BILLING_PRICE_CHANGE_NOTICE', 'V144_TEST')
                """);
        owner.update("""
                INSERT INTO polar_audit.audit_events (tenant_id, actor_type, action, entity_type)
                VALUES (NULL, 'SYSTEM', 'COMPLIANCE_REVIEW_SIGNED', 'V144_TEST')
                """);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE action IN ('BILLING_PRICE_CHANGE_NOTICE', 'COMPLIANCE_REVIEW_SIGNED')
                  AND entity_type = 'V144_TEST'
                """, Integer.class)).isEqualTo(2);

        String jobConstraint = owner.queryForObject("""
                SELECT pg_get_constraintdef(oid) FROM pg_constraint
                WHERE conrelid = 'polar_sys.sys_job_runs'::regclass
                  AND conname = 'ck_sys_job_runs_job_name'
                """, String.class);
        assertThat(jobConstraint).contains("BILLING_RECONCILE");
    }

    private static String auditActionConstraint(JdbcTemplate owner) {
        return owner.queryForObject("""
                SELECT pg_get_constraintdef(oid) FROM pg_constraint
                WHERE conrelid = 'polar_audit.audit_events'::regclass
                  AND conname = 'ck_audit_events_action'
                """, String.class);
    }

    private static int indexCount(JdbcTemplate owner) {
        Integer count = owner.queryForObject("""
                SELECT count(*) FROM pg_indexes
                WHERE schemaname = 'polar_billing'
                  AND indexname = 'uq_billing_credit_notes_gateway_refund'
                """, Integer.class);
        return count == null ? 0 : count;
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("runtimePassword", "change-me"));
    }
}
