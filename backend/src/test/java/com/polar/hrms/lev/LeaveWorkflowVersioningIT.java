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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-LEAVE-004: editing a workflow creates a new version; in-flight requests
 * keep the version they started with.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveWorkflowVersioningIT extends LeaveITSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17")
                    .withDatabaseName("phase13_workflow_version")
                    .withUsername("postgres")
                    .withPassword("postgres");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void editingWorkflowCreatesNewVersionAndInFlightRequestsKeepOldStages() {
        Scenario scenario = setupTeamScenario(POSTGRES, "wfver", false);
        String typeId = createLeaveType(
                scenario.admin(), "AL", "Annual Leave", true).get("leaveTypeId").asString();
        String policyId = createPolicyWithHrStage(scenario.admin(), typeId);

        ResponseEntity<JsonNode> originalWorkflow = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies/" + policyId + "/workflow",
                null,
                scenario.admin().token());
        assertThat(originalWorkflow.getStatusCode()).isEqualTo(HttpStatus.OK);
        String oldWorkflowId = originalWorkflow.getBody().get("workflowId").asString();
        assertThat(originalWorkflow.getBody().get("version").asInt()).isEqualTo(1);

        LocalDate firstDate = nextWorkingDay();
        String firstRequestId = requestId(applyLeave(
                scenario.employee(), typeId, firstDate, firstDate, false, null,
                "Before edit"));
        ResponseEntity<JsonNode> firstDetail = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + firstRequestId,
                null,
                scenario.employee().token());
        assertThat(firstDetail.getBody().get("request").get("workflowVersion").asInt())
                .isEqualTo(1);
        assertThat(firstDetail.getBody().get("request").get("currentStageOrder").asInt())
                .isEqualTo(1);

        // Manager approves stage 1; the request is now at the HR stage of version 1.
        assertThat(approveLeave(scenario.manager(), firstRequestId, "Manager ok")
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        // HR edits the workflow down to a single manager stage.
        Map<String, Object> update = new HashMap<>();
        update.put("stages", List.of(Map.of(
                "stageOrder", 1,
                "stageName", "Manager only",
                "approverType", "MANAGER",
                "approverConfig", Map.of(),
                "isMandatory", true,
                "escalationHours", 24,
                "autoApproveOnEscalation", false)));
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId + "/workflow",
                update,
                scenario.admin().token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("version").asInt()).isEqualTo(2);
        assertThat(updated.getBody().get("workflowId").asString()).isNotEqualTo(oldWorkflowId);
        assertThat(updated.getBody().get("stages")).hasSize(1);
        assertThat(updated.getBody().get("stages").get(0).get("stageName").asString())
                .isEqualTo("Manager only");

        // The in-flight request still resolves version 1 and its HR stage.
        ResponseEntity<JsonNode> inFlight = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + firstRequestId,
                null,
                scenario.employee().token());
        assertThat(inFlight.getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
        assertThat(inFlight.getBody().get("request").get("workflowVersion").asInt())
                .isEqualTo(1);
        assertThat(inFlight.getBody().get("request").get("currentStageOrder").asInt())
                .isEqualTo(2);
        assertThat(inFlight.getBody().get("request").get("currentStageName").asString())
                .isEqualTo("HR approval");

        // HR final approval on the in-flight request still completes it.
        ResponseEntity<JsonNode> completed = approveLeave(
                scenario.admin(), firstRequestId, "HR final");
        assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(completed.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");

        // A new request picks version 2 and the new single stage.
        LocalDate secondDate = nextWorkingDay().plusDays(7);
        String secondRequestId = requestId(applyLeave(
                scenario.employee(), typeId, secondDate, secondDate, false, null,
                "After edit"));
        ResponseEntity<JsonNode> secondDetail = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + secondRequestId,
                null,
                scenario.employee().token());
        assertThat(secondDetail.getBody().get("request").get("workflowVersion").asInt())
                .isEqualTo(2);
        assertThat(secondDetail.getBody().get("request").get("currentStageOrder").asInt())
                .isEqualTo(1);
        assertThat(secondDetail.getBody().get("request").get("currentStageName").asString())
                .isEqualTo("Manager only");
        ResponseEntity<JsonNode> secondApproved = approveLeave(
                scenario.manager(), secondRequestId, "Manager final");
        assertThat(secondApproved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondApproved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer versions = owner.queryForObject("""
                SELECT COUNT(*) FROM polar_lev.lev_leave_approval_workflows
                WHERE tenant_id = ? AND leave_policy_id = ?::uuid
                  AND is_deleted = FALSE
                """, Integer.class, scenario.admin().tenantId(), policyId);
        assertThat(versions).isEqualTo(2);
        Integer active = owner.queryForObject("""
                SELECT COUNT(*) FROM polar_lev.lev_leave_approval_workflows
                WHERE tenant_id = ? AND leave_policy_id = ?::uuid
                  AND is_deleted = FALSE AND is_active = TRUE
                """, Integer.class, scenario.admin().tenantId(), policyId);
        assertThat(active).isEqualTo(1);
    }

    private String createPolicyWithHrStage(Session admin, String leaveTypeId) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", new BigDecimal("12.00"));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", false);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", true);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/leave/policies", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("leavePolicyId").asString();
    }
}
