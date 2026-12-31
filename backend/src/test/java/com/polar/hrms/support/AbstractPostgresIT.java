package com.polar.hrms.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Shared base for PostgreSQL 17 test containers for Phase 2 integration tests.
 *
 * <p>Each concrete test class must declare its own static {@code @Container
 * PostgreSQLContainer<?> postgres} field and annotate the class with
 * {@code @SpringBootTest} and {@code @Testcontainers}. The
 * {@link #databaseProperties} method registers the container's connection
 * details as dynamic properties. The application datasource uses the
 * restricted {@code polar_runtime} role. Flyway uses the container owner
 * credentials through the DB_* values. Tests that need to inspect
 * RLS-protected rows either open a tenant context or use an owner connection
 * deliberately.</p>
 */
@AutoConfigureTestRestTemplate
public abstract class AbstractPostgresIT {

    protected static final String RUNTIME_PASSWORD = "change-me";
    protected static final String RUNTIME_USERNAME = "polar_runtime";

    @Autowired
    protected TestRestTemplate restTemplate;

    /**
     * Registers the test container's connection details as dynamic properties.
     * Concrete test classes must call this from their own {@code @DynamicPropertySource}
     * method, passing their static {@code postgres} container field.
     *
     * <p>We register both {@code spring.datasource.url} (for Spring Boot's
     * DataSourceAutoConfiguration) and {@code DB_URL} (for Flyway and our
     * application.yml). The suppliers are evaluated lazily by Spring, but
     * Testcontainers starts the container in a BeforeAllCallback which runs
     * before the Spring context initializes.</p>
     */
    protected static void databaseProperties(DynamicPropertyRegistry registry, PostgreSQLContainer<?> postgres) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        // Do NOT override spring.datasource.username/password here.
        // The application.yml uses ${APP_DB_RUNTIME_USERNAME} and ${APP_DB_RUNTIME_PASSWORD}
        // which are set below. Surefire also provides them as system properties.
        registry.add("DB_URL", postgres::getJdbcUrl);
        registry.add("DB_USERNAME", postgres::getUsername);
        registry.add("DB_PASSWORD", postgres::getPassword);
        registry.add("APP_DB_RUNTIME_USERNAME", () -> RUNTIME_USERNAME);
        registry.add("APP_DB_RUNTIME_PASSWORD", () -> RUNTIME_PASSWORD);
    }

    /**
     * Owner connection for assertions that must see all rows without RLS
     * filtering. Never used by application code.
     */
    protected JdbcTemplate ownerJdbcTemplate(PostgreSQLContainer<?> postgres) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        return new JdbcTemplate(dataSource);
    }
}