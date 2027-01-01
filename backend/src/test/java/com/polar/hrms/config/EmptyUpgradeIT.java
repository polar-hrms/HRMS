package com.polar.hrms.config;

import org.flywaydb.core.Flyway;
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
 * Re-verification upgrade coverage: an empty disposable database migrates to the
 * current head without failed migrations.
 */
@Testcontainers
class EmptyUpgradeIT {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @Test
    void emptyDatabaseReachesCurrentHead() {
        Flyway latest = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("runtimePassword", "change-me"))
                .load();
        latest.migrate();
        assertThat(latest.info().current().getVersion().toString()).isEqualTo("146");
        JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM public.flyway_schema_history WHERE success = FALSE",
                Integer.class)).isZero();
        assertThat(owner.queryForObject(
                "SELECT count(*) FROM public.flyway_schema_history",
                Integer.class)).isGreaterThanOrEqualTo(127);
    }
}
