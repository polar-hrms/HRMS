package com.polar.hrms.audit;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves {@code safe_metadata} never stores credential, token, contact, or
 * government-identifier keys, whether the caller passes them directly or the
 * service snapshots an employee.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditSafeMetadataIT extends Phase9ITSupport {

    private static final String[] FORBIDDEN_KEYS = {
            "password", "token", "email", "phone", "address",
            "dateOfBirth", "salary", "aadhaar", "pan"
    };

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private AuditService auditService;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void forbiddenKeysAreDroppedBeforeTheInsert() {
        Session admin = registerAndLogin("audit-metadata-keys");
        UUID marker = UUID.randomUUID();

        Map<String, Object> metadata = new LinkedHashMap<>();
        for (String key : FORBIDDEN_KEYS) {
            metadata.put(key, "SENSITIVE-VALUE-" + key);
        }
        metadata.put("nested", Map.of("token", "SENSITIVE-NESTED", "reason", "safe-reason"));
        metadata.put("employeeCode", "EMP-0001");

        transactionCallback.executeInTenant(admin.tenantId(), () -> {
            auditService.recordSystem(admin.tenantId(), "EMPLOYEE_UPDATED",
                    "EMPLOYEE", marker, metadata);
            return null;
        });

        String stored = ownerJdbcTemplate(POSTGRES).queryForObject(
                """
                SELECT safe_metadata::text
                FROM polar_audit.audit_events
                WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_UPDATED'
                """,
                String.class, marker);

        assertThat(stored).contains("employeeCode").contains("safe-reason");
        for (String key : FORBIDDEN_KEYS) {
            assertThat(stored)
                    .as("forbidden key %s must not be stored", key)
                    .doesNotContain("\"" + key + "\"")
                    .doesNotContain("SENSITIVE-VALUE-" + key);
        }
        assertThat(stored).doesNotContain("SENSITIVE-NESTED");
    }

    @Test
    void employeeCreationMetadataContainsNoEmployeePii() {
        Session admin = registerAndLogin("audit-metadata-employee");
        String email = "metadata-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Meta", "Data");

        String stored = ownerJdbcTemplate(POSTGRES).queryForObject(
                """
                SELECT safe_metadata::text
                FROM polar_audit.audit_events
                WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_CREATED'
                """,
                String.class, employeeId);

        assertThat(stored).contains("employeeCode");
        assertThat(stored).doesNotContain(email);
        assertThat(stored).doesNotContain("+91 90000 00000");
        for (String key : FORBIDDEN_KEYS) {
            assertThat(stored)
                    .as("forbidden key %s must not be stored", key)
                    .doesNotContain("\"" + key + "\"");
        }
    }
}
