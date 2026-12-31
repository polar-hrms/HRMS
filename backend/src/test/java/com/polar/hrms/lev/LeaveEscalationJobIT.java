package com.polar.hrms.lev;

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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveEscalationJobIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void jobEscalatesOverdueNonAutoStageOnceAndNotifiesReviewers() {
        Scenario scenario = setupTeamScenario(POSTGRES, "escalate-notify", true);
        String policyId = policyId(scenario.admin(), scenario.leaveTypeId());
        configureWorkflow(scenario.admin(), policyId, false);

        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Needs escalation");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        owner.update("""
                UPDATE polar_lev.lev_leave_requests
                SET applied_at = CURRENT_TIMESTAMP - INTERVAL '2 hours'
                WHERE tenant_id = ? AND leave_request_id = ?::uuid
                """, scenario.admin().tenantId(), requestId);

        ResponseEntity<JsonNode> run = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/LEAVE_ESCALATION_SCAN/run",
                null,
                scenario.admin().token());
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(run.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(run.getBody().get("processedCount").asInt()).isEqualTo(1);

        List<Map<String, Object>> approvals = owner.queryForList("""
                SELECT action, acted_by FROM polar_lev.lev_leave_approvals
                WHERE tenant_id = ? AND leave_request_id = ?::uuid
                ORDER BY acted_at
                """, scenario.admin().tenantId(), requestId);
        assertThat(approvals).hasSize(1);
        assertThat(approvals.get(0).get("action")).isEqualTo("ESCALATED");

        ResponseEntity<JsonNode> detail = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId,
                null,
                scenario.admin().token());
        assertThat(detail.getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
        assertThat(owner.queryForList("""
                SELECT action FROM polar_audit.audit_events
                WHERE tenant_id = ? AND entity_id = ?::uuid
                  AND action = 'LEAVE_ESCALATED'
                """, String.class, scenario.admin().tenantId(), requestId))
                .hasSize(1);
        Integer notifications = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND entity_id = ?::uuid
                  AND template_code = 'LEAVE_ESCALATED'
                """, Integer.class, scenario.admin().tenantId(), requestId);
        assertThat(notifications).isGreaterThan(0);

        ResponseEntity<JsonNode> secondRun = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/LEAVE_ESCALATION_SCAN/run",
                null,
                scenario.admin().token());
        assertThat(secondRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondRun.getBody().get("processedCount").asInt()).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_lev.lev_leave_approvals
                WHERE tenant_id = ? AND leave_request_id = ?::uuid
                  AND action = 'ESCALATED'
                """, Integer.class, scenario.admin().tenantId(), requestId))
                .isEqualTo(1);
    }

    @Test
    void jobAutoApprovesOverdueStageAndFinalizesRequest() {
        Scenario scenario = setupTeamScenario(POSTGRES, "escalate-auto", true);
        String policyId = policyId(scenario.admin(), scenario.leaveTypeId());
        configureWorkflow(scenario.admin(), policyId, true);

        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Auto escalation leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        owner.update("""
                UPDATE polar_lev.lev_leave_requests
                SET applied_at = CURRENT_TIMESTAMP - INTERVAL '2 hours'
                WHERE tenant_id = ? AND leave_request_id = ?::uuid
                """, scenario.admin().tenantId(), requestId);

        ResponseEntity<JsonNode> run = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/LEAVE_ESCALATION_SCAN/run",
                null,
                scenario.admin().token());
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(run.getBody().get("status").asString())
                .as(run.getBody().toString())
                .isEqualTo("COMPLETED");
        assertThat(run.getBody().get("processedCount").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> detail = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId,
                null,
                scenario.admin().token());
        assertThat(detail.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        List<String> actions = owner.queryForList("""
                SELECT action FROM polar_lev.lev_leave_approvals
                WHERE tenant_id = ? AND leave_request_id = ?::uuid
                ORDER BY acted_at
                """, String.class, scenario.admin().tenantId(), requestId);
        assertThat(actions).contains("APPROVED");
        assertThat(owner.queryForList("""
                SELECT change_type FROM polar_att.att_attendance_history h
                JOIN polar_att.att_records r ON r.attendance_id = h.attendance_id
                WHERE h.tenant_id = ? AND r.employee_id = ?::uuid
                  AND r.attendance_date = ?
                """, String.class, scenario.admin().tenantId(),
                scenario.employeeId(), day)).contains("LEAVE_APPROVED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND entity_id = ?::uuid
                  AND action IN ('LEAVE_ESCALATED', 'LEAVE_APPROVED')
                  AND actor_type = 'SYSTEM'
                """, Integer.class, scenario.admin().tenantId(), requestId))
                .isEqualTo(2);

        ResponseEntity<JsonNode> secondRun = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/LEAVE_ESCALATION_SCAN/run",
                null,
                scenario.admin().token());
        assertThat(secondRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondRun.getBody().get("processedCount").asInt()).isZero();
        Map<String, Object> balance = findBalance(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), day.getYear());
        assertThat(java.math.BigDecimal.class.cast(balance.get("balance_days")))
                .isEqualByComparingTo("11.00");
    }

    private String policyId(Session admin, String leaveTypeId) {
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies?leaveTypeId=" + leaveTypeId,
                null,
                admin.token());
        assertThat(policies.getStatusCode()).isEqualTo(HttpStatus.OK);
        return policies.getBody().get(0).get("leavePolicyId").asString();
    }

    private void configureWorkflow(Session admin, String policyId, boolean autoApprove) {
        Map<String, Object> stage = new HashMap<>();
        stage.put("stageOrder", 1);
        stage.put("stageName", "Reporting manager approval");
        stage.put("approverType", "MANAGER");
        stage.put("approverConfig", Map.of());
        stage.put("isMandatory", true);
        stage.put("escalationHours", 1);
        stage.put("autoApproveOnEscalation", autoApprove);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId + "/workflow",
                Map.of("stages", List.of(stage)),
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
