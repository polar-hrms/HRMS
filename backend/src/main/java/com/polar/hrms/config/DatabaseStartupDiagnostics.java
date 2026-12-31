package com.polar.hrms.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Development-only startup evidence that the application datasource and Flyway
 * use different database roles.
 */
@Component
@Profile("dev")
public class DatabaseStartupDiagnostics implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseStartupDiagnostics.class);

    private final JdbcTemplate jdbcTemplate;
    private final String flywayOwner;

    public DatabaseStartupDiagnostics(
            JdbcTemplate jdbcTemplate,
            @Value("${spring.flyway.user}") String flywayOwner) {
        this.jdbcTemplate = jdbcTemplate;
        this.flywayOwner = flywayOwner;
    }

    @Override
    public void run(ApplicationArguments args) {
        String applicationUser = jdbcTemplate.queryForObject("SELECT current_user", String.class);
        String sessionTimeZone = jdbcTemplate.queryForObject("SHOW TimeZone", String.class);
        log.info("Application datasource user: {}; Flyway owner user: {}; JDBC session timezone: {}",
                applicationUser, flywayOwner, sessionTimeZone);
    }
}
