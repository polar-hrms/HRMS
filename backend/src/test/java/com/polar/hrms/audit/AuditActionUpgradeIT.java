package com.polar.hrms.audit;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Upgrade coverage for GAP-M1-01: the four AUTH_MFA_* actions added by V99
 * must remain valid when the schema is upgraded through V100..V110.
 */
@Testcontainers
class AuditActionUpgradeIT {

    private static final Pattern SQL_LITERAL = Pattern.compile("'((?:[^']|'')*)'");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @Test
    void v99AuditRowsSurviveLatestMigrationAndNewMfaAuditRowCanBeInserted() {
        Flyway toV99 = flyway().target(MigrationVersion.fromVersion("99")).load();
        toV99.migrate();

        JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));

        Set<String> v99Actions = constraintActions(owner);
        assertThat(v99Actions)
                .as("V99 allowed audit actions")
                .hasSize(155)
                .contains(
                        "AUTH_MFA_ENROLLED",
                        "AUTH_MFA_VERIFIED",
                        "AUTH_MFA_DISABLED",
                        "AUTH_MFA_RESET");

        for (String action : v99Actions) {
            owner.update(
                    "INSERT INTO polar_audit.audit_events (tenant_id, actor_type, action) "
                            + "VALUES (NULL, 'SYSTEM', ?)",
                    action);
        }
        assertThat(auditCounts(owner)).hasSize(155);

        Flyway latest = flyway().load();
        latest.migrate();

        assertThat(latest.info().current().getVersion().toString()).isEqualTo("146");
        Integer failedHistory = owner.queryForObject(
                "SELECT count(*) FROM public.flyway_schema_history WHERE success = FALSE",
                Integer.class);
        assertThat(failedHistory).as("failed Flyway history rows").isZero();

        Map<String, Integer> counts = auditCounts(owner);
        assertThat(counts).hasSize(155);
        for (String action : v99Actions) {
            assertThat(counts.get(action))
                    .as("retained V99 audit rows for %s", action)
                    .isEqualTo(1);
        }

        owner.update(
                "INSERT INTO polar_audit.audit_events (tenant_id, actor_type, action, entity_type) "
                        + "VALUES (NULL, 'SYSTEM', 'AUTH_MFA_ENROLLED', 'UPGRADE_TEST')");
        Integer newMfaRows = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE action = 'AUTH_MFA_ENROLLED'",
                Integer.class);
        assertThat(newMfaRows).as("new MFA audit row after latest migration").isEqualTo(2);
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("runtimePassword", "change-me"));
    }

    private static Set<String> constraintActions(JdbcTemplate owner) {
        String definition = owner.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                        + "WHERE conrelid = 'polar_audit.audit_events'::regclass "
                        + "AND conname = 'ck_audit_events_action'",
                String.class);
        Set<String> values = new TreeSet<>();
        Matcher matcher = SQL_LITERAL.matcher(definition);
        while (matcher.find()) {
            values.add(matcher.group(1).replace("''", "'"));
        }
        return values;
    }

    private static Map<String, Integer> auditCounts(JdbcTemplate owner) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        owner.query(
                "SELECT action, count(*) FROM polar_audit.audit_events GROUP BY action",
                rs -> {
                    counts.put(rs.getString(1), rs.getInt(2));
                });
        return counts;
    }
}
