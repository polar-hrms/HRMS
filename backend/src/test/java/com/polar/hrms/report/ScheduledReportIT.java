package com.polar.hrms.report;

import tools.jackson.databind.JsonNode;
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

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M9-03: scheduled reports CRUD, manual run-now, scheduler job execution,
 * email outbox delivery, audit, validation and tenant isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ScheduledReportIT extends com.polar.hrms.lev.LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void schedulesRenderAndEnqueueOnRunNowAndJob() {
        Session admin = registerAndLogin("report-schedule");
        Map<String, Object> body = new HashMap<>();
        body.put("reportCode", "HEADCOUNT");
        body.put("format", "CSV");
        body.put("frequency", "DAILY");
        body.put("recipients", List.of(admin.email()));
        body.put("nextRunAt", Instant.now().minusSeconds(60).toString());

        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/reports/schedules", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String scheduleId = created.getBody().get("scheduleId").asString();
        assertThat(created.getBody().get("reportCode").asString()).isEqualTo("HEADCOUNT");
        assertThat(created.getBody().get("format").asString()).isEqualTo("CSV");

        // Update to XLSX and weekly.
        body.put("format", "XLSX");
        body.put("frequency", "WEEKLY");
        ResponseEntity<JsonNode> updated = exchange(HttpMethod.PUT,
                "/api/v1/reports/schedules/" + scheduleId, body, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("format").asString()).isEqualTo("XLSX");
        assertThat(updated.getBody().get("frequency").asString()).isEqualTo("WEEKLY");

        // Run-now renders and enqueues an outbox row.
        ResponseEntity<JsonNode> runNow = exchange(HttpMethod.POST,
                "/api/v1/reports/schedules/" + scheduleId + "/run-now",
                null, admin.token());
        assertThat(runNow.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(runNow.getBody().get("lastStatus").asString()).isEqualTo("SUCCESS");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantId = admin.tenantId();
        Integer outbox = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_outbox
                WHERE tenant_id = ? AND template_code = 'REPORT_SCHEDULE_DELIVERED'
                """, Integer.class, tenantId);
        assertThat(outbox).isGreaterThanOrEqualTo(1);
        Integer audits = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ? "
                        + "AND action = 'REPORT_SCHEDULE_RUN'",
                Integer.class, tenantId);
        assertThat(audits).isEqualTo(1);

        // Make the schedule due again, then the scheduler job runs it.
        body.put("nextRunAt", Instant.now().minusSeconds(60).toString());
        assertThat(exchange(HttpMethod.PUT,
                "/api/v1/reports/schedules/" + scheduleId, body, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> jobRun = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/REPORT_SCHEDULE_RUN/run", null, admin.token());
        assertThat(jobRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        Integer auditsAfterJob = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ? "
                        + "AND action = 'REPORT_SCHEDULE_RUN'",
                Integer.class, tenantId);
        assertThat(auditsAfterJob).isGreaterThanOrEqualTo(2);

        // List shows one schedule.
        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/reports/schedules", null, admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().size()).isEqualTo(1);

        // Validation: unknown report, foreign recipient and format.
        Map<String, Object> badCode = new HashMap<>(body);
        badCode.put("reportCode", "NOT_A_REPORT");
        assertThat(exchange(HttpMethod.POST, "/api/v1/reports/schedules",
                badCode, admin.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        Map<String, Object> badRecipient = new HashMap<>(body);
        badRecipient.put("recipients", List.of("outsider@other-tenant.example.com"));
        assertThat(exchange(HttpMethod.POST, "/api/v1/reports/schedules",
                badRecipient, admin.token()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        Map<String, Object> badFormat = new HashMap<>(body);
        badFormat.put("format", "PDF");
        assertThat(exchange(HttpMethod.POST, "/api/v1/reports/schedules",
                badFormat, admin.token()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Non-admin user cannot manage schedules.
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "report-schedule-emp@example.com", "EMPLOYEE",
                "Report", "Emp");
        assertThat(exchange(HttpMethod.GET, "/api/v1/reports/schedules",
                null, employee.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Another tenant cannot see, run or delete this schedule.
        Session other = registerAndLogin("report-schedule-other");
        assertThat(exchange(HttpMethod.GET, "/api/v1/reports/schedules",
                null, other.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/reports/schedules/" + scheduleId + "/run-now",
                null, other.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.DELETE,
                "/api/v1/reports/schedules/" + scheduleId,
                null, other.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Delete works for owner and removes it.
        assertThat(exchange(HttpMethod.DELETE,
                "/api/v1/reports/schedules/" + scheduleId,
                null, admin.token()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(exchange(HttpMethod.GET, "/api/v1/reports/schedules",
                null, admin.token()).getBody().size()).isZero();
    }
}
