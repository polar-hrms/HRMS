package com.polar.hrms.report;

import com.polar.hrms.lev.LeaveITSupport;
import org.junit.jupiter.api.Test;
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

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Re-verification of GAP-M9-03: at send time the creator and each recipient
 * must still be an active, permitted tenant user; each recipient receives only
 * the report rows their own permissions allow; deactivated users get nothing;
 * stored filters are applied.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ScheduledReportAccessIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void creatorAndRecipientsAreCheckedAtSendTimeAndScopeIsPerRecipient() {
        Session admin = registerAndLogin("rep-access");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        // Custom role: can schedule reports but only sees the reporting chain.
        ResponseEntity<JsonNode> role = exchange(HttpMethod.POST, "/api/v1/tenant/roles",
                Map.of("code", "REPORT_MGR", "name", "Report Manager",
                        "permissionCodes", List.of("SCHEDULER_JOB_RUN",
                                "EMPLOYEE_READ_TEAM", "EMPLOYEE_READ_SELF")),
                admin.token());
        assertThat(role.getStatusCode()).isEqualTo(HttpStatus.OK);

        String managerEmail = "rep-manager-" + admin.slug() + "@example.com";
        Session managerBefore = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "EMPLOYEE", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String raviEmail = "rep-ravi-" + admin.slug() + "@example.com";
        createTenantUserWithRole(
                POSTGRES, admin, raviEmail, "EMPLOYEE", "Ravi", "Report",
                managerEmployeeId);
        String omarEmail = "rep-omar-" + admin.slug() + "@example.com";
        createTenantUserWithRole(
                POSTGRES, admin, omarEmail, "EMPLOYEE", "Omar", "Other");
        String workerEmail = "rep-worker-" + admin.slug() + "@example.com";
        createTenantUserWithRole(
                POSTGRES, admin, workerEmail, "EMPLOYEE", "Wendy", "Worker");
        String secondAdminEmail = "rep-admin2-" + admin.slug() + "@example.com";
        createTenantUserWithRole(
                POSTGRES, admin, secondAdminEmail, "TENANT_ADMIN", "Ada", "Admin");

        UUID managerUserId = userId(owner, admin.tenantId(), managerEmail);
        UUID raviUserId = userId(owner, admin.tenantId(), raviEmail);
        UUID adminUserId = userId(owner, admin.tenantId(), admin.email());
        UUID workerUserId = userId(owner, admin.tenantId(), workerEmail);
        UUID secondAdminUserId = userId(owner, admin.tenantId(), secondAdminEmail);

        ResponseEntity<JsonNode> assigned = exchange(HttpMethod.PUT,
                "/api/v1/tenant/users/" + managerUserId + "/role",
                Map.of("roleCode", "REPORT_MGR"), admin.token());
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        Session manager = login(managerEmail);

        // Manager creates a schedule with a stored filter and mixed recipients.
        Map<String, Object> body = new HashMap<>();
        body.put("reportCode", "HEADCOUNT");
        body.put("format", "CSV");
        body.put("frequency", "DAILY");
        body.put("recipients", List.of(managerEmail, raviEmail, admin.email(),
                workerEmail, secondAdminEmail));
        body.put("filters", Map.of("q", "Ravi"));
        body.put("nextRunAt", Instant.now().minusSeconds(60).toString());
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/reports/schedules", body, manager.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String scheduleId = created.getBody().get("scheduleId").asString();

        // Scheduler job run.
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/REPORT_SCHEDULE_RUN/run", null, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        // Manager recipient: team scope (Ravi, not Omar) and filter applied.
        List<String> managerBodies = outboxBodies(owner, admin.tenantId(), managerUserId);
        assertThat(managerBodies).hasSize(1);
        assertThat(managerBodies.get(0)).contains("Ravi").doesNotContain("Omar");
        // Admin recipient: tenant scope, but the stored filter still applies.
        List<String> adminBodies = outboxBodies(owner, admin.tenantId(), adminUserId);
        assertThat(adminBodies).hasSize(1);
        assertThat(adminBodies.get(0)).contains("Ravi").doesNotContain("Omar");
        // Second admin recipient receives the report.
        assertThat(outboxBodies(owner, admin.tenantId(), secondAdminUserId)).hasSize(1);
        // Recipients without report permission get nothing.
        assertThat(outboxBodies(owner, admin.tenantId(), raviUserId)).isEmpty();
        assertThat(outboxBodies(owner, admin.tenantId(), workerUserId)).isEmpty();

        // Deactivate the second admin recipient: others still receive, it does not.
        owner.update("""
                UPDATE polar_tenant.tenant_users
                   SET is_active = FALSE, status = 0, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_user_id = ?
                """, secondAdminUserId);
        makeDue(owner, scheduleId);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/REPORT_SCHEDULE_RUN/run", null, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(outboxBodies(owner, admin.tenantId(), secondAdminUserId)).hasSize(1);
        assertThat(outboxBodies(owner, admin.tenantId(), adminUserId)).hasSize(2);
        assertThat(outboxBodies(owner, admin.tenantId(), managerUserId)).hasSize(2);

        // Deactivate the creator: the schedule must not send and is marked FAILED.
        owner.update("""
                UPDATE polar_tenant.tenant_users
                   SET is_active = FALSE, status = 0, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_user_id = ?
                """, managerUserId);
        makeDue(owner, scheduleId);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/REPORT_SCHEDULE_RUN/run", null, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(outboxBodies(owner, admin.tenantId(), adminUserId)).hasSize(2);
        assertThat(outboxBodies(owner, admin.tenantId(), managerUserId)).hasSize(2);
        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/reports/schedules", null, admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode schedule = list.getBody().get(0);
        assertThat(schedule.get("lastStatus").asString()).isEqualTo("FAILED");
    }

    private static UUID userId(JdbcTemplate owner, UUID tenantId, String email) {
        return owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                 WHERE tenant_id = ? AND lower(email) = lower(?)
                """, UUID.class, tenantId, email);
    }

    private static void makeDue(JdbcTemplate owner, String scheduleId) {
        owner.update("""
                UPDATE polar_sys.sys_report_schedules
                   SET next_run_at = CURRENT_TIMESTAMP - interval '1 minute'
                 WHERE schedule_id = ?
                """, UUID.fromString(scheduleId));
    }

    private static List<String> outboxBodies(
            JdbcTemplate owner, UUID tenantId, UUID userId) {
        return owner.queryForList("""
                SELECT body FROM polar_notif.notif_outbox
                 WHERE tenant_id = ? AND user_id = ?
                   AND template_code = 'REPORT_SCHEDULE_DELIVERED'
                 ORDER BY created_at
                """, String.class, tenantId, userId);
    }
}
