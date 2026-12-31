package com.polar.hrms.notif;

import com.polar.hrms.att.AttendanceITSupport;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M8-03: notification channel preferences, tenant defaults and isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NotificationPreferencesIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private WorkflowNotifier notifier;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Test
    void preferencesResolveChannelsAndTenantDefaultsWithIsolation() {
        Session admin = registerAndLogin("notif-pref");
        String employeeEmail = "pref-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Priya", "Prefs");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID employeeUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, admin.tenantId(), employeeEmail);

        // Defaults are enabled and readable by the signed-in employee.
        ResponseEntity<JsonNode> initial = exchange(HttpMethod.GET,
                "/api/v1/notifications/preferences", null, employee.token());
        assertThat(initial.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initial.getBody().get("preferences").size()).isEqualTo(7);
        assertThat(initial.getBody().get("preferences").valueStream()
                .allMatch(item -> item.get("inApp").asBoolean()
                        && item.get("email").asBoolean())).isTrue();

        // Email disabled for EMPLOYEE: in-app row exists, no email outbox row.
        ResponseEntity<JsonNode> emailOff = exchange(HttpMethod.PUT,
                "/api/v1/notifications/preferences",
                Map.of("preferences", List.of(
                        Map.of("category", "EMPLOYEE", "inApp", true, "email", false))),
                employee.token());
        assertThat(emailOff.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emailOff.getBody().get("preferences").valueStream()
                .filter(item -> "EMPLOYEE".equals(item.get("category").asString()))
                .findFirst().orElseThrow().get("email").asBoolean()).isFalse();
        UUID eventOne = UUID.randomUUID();
        emit(admin.tenantId(), employeeUserId, eventOne);
        assertThat(count("notif_notifications", admin.tenantId(), eventOne)).isEqualTo(1);
        assertThat(count("notif_outbox", admin.tenantId(), eventOne)).isZero();

        // In-app disabled and email enabled: email outbox row exists, no inbox row.
        ResponseEntity<JsonNode> inAppOff = exchange(HttpMethod.PUT,
                "/api/v1/notifications/preferences",
                Map.of("preferences", List.of(
                        Map.of("category", "EMPLOYEE", "inApp", false, "email", true))),
                employee.token());
        assertThat(inAppOff.getStatusCode()).isEqualTo(HttpStatus.OK);
        UUID eventTwo = UUID.randomUUID();
        emit(admin.tenantId(), employeeUserId, eventTwo);
        assertThat(count("notif_notifications", admin.tenantId(), eventTwo)).isZero();
        assertThat(count("notif_outbox", admin.tenantId(), eventTwo)).isEqualTo(1);

        // Tenant admin sets defaults; a new user inherits them.
        ResponseEntity<JsonNode> defaults = exchange(HttpMethod.PUT,
                "/api/v1/notifications/preferences/defaults",
                Map.of("preferences", List.of(
                        Map.of("category", "EMPLOYEE", "inApp", false, "email", false))),
                admin.token());
        assertThat(defaults.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secondEmail = "pref-second-" + admin.slug() + "@example.com";
        Session second = createTenantUserWithRole(
                POSTGRES, admin, secondEmail, "EMPLOYEE", "Sana", "Prefs");
        UUID secondUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, admin.tenantId(), secondEmail);
        ResponseEntity<JsonNode> secondPrefs = exchange(HttpMethod.GET,
                "/api/v1/notifications/preferences", null, second.token());
        JsonNode employeeCategory = secondPrefs.getBody().get("preferences").valueStream()
                .filter(item -> "EMPLOYEE".equals(item.get("category").asString()))
                .findFirst().orElseThrow();
        assertThat(employeeCategory.get("inApp").asBoolean()).isFalse();
        assertThat(employeeCategory.get("email").asBoolean()).isFalse();
        UUID eventThree = UUID.randomUUID();
        emit(admin.tenantId(), secondUserId, eventThree);
        assertThat(count("notif_notifications", admin.tenantId(), eventThree)).isZero();
        assertThat(count("notif_outbox", admin.tenantId(), eventThree)).isZero();

        // Employees cannot change tenant defaults, and another tenant is isolated.
        ResponseEntity<JsonNode> employeeDefaults = exchange(HttpMethod.PUT,
                "/api/v1/notifications/preferences/defaults",
                Map.of("preferences", List.of(
                        Map.of("category", "LEAVE", "inApp", true, "email", true))),
                employee.token());
        assertThat(employeeDefaults.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Session other = registerAndLogin("notif-pref-other");
        String otherEmail = "pref-other-" + other.slug() + "@example.com";
        Session otherEmployee = createTenantUserWithRole(
                POSTGRES, other, otherEmail, "EMPLOYEE", "Owen", "Other");
        ResponseEntity<JsonNode> otherPrefs = exchange(HttpMethod.GET,
                "/api/v1/notifications/preferences", null, otherEmployee.token());
        assertThat(otherPrefs.getBody().get("preferences").valueStream()
                .allMatch(item -> item.get("inApp").asBoolean()
                        && item.get("email").asBoolean())).isTrue();

        Boolean audited = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'NOTIFICATION_PREFERENCES_UPDATED'
                """, Boolean.class, admin.tenantId());
        assertThat(audited).isTrue();
    }

    private void emit(UUID tenantId, UUID userId, UUID entityId) {
        transactionCallback.executeInTenant(tenantId, () -> {
            notifier.notifyUsersInTenant(tenantId, List.of(userId),
                    "EMPLOYEE_CHANGE_REQUEST_SUBMITTED", "TEST", entityId, null,
                    Map.of("employeeName", "Test Employee", "fieldName", "contactNumber"));
            return null;
        });
    }

    private int count(String table, UUID tenantId, UUID entityId) {
        Integer value = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_notif." + table
                        + " WHERE tenant_id = ? AND entity_id = ?",
                Integer.class, tenantId, entityId);
        return value == null ? 0 : value;
    }
}
