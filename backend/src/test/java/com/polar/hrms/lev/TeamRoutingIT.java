package com.polar.hrms.lev;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * WF-ORG-002 / WF-LEAVE-003 / WF-ORG-003: team leads route leave approvals and
 * see their team's pending requests; an unassigned manager stage is skipped to
 * the next resolvable stage; the org chart is scoped for managers.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TeamRoutingIT extends LeaveITSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17")
                    .withDatabaseName("team_routing")
                    .withUsername("postgres")
                    .withPassword("postgres");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void teamLeadReviewsTeamMemberLeaveAndUnassignedManagerStageSkipsToHr() {
        Session admin = registerAndLogin("teamrt");
        String leadEmail = "lead-" + admin.slug() + "@example.com";
        Session lead = createTenantUserWithRole(
                POSTGRES, admin, leadEmail, "MANAGER", "Lee", "Lead");
        String leadEmployeeId = findEmployeeId(admin, leadEmail);

        String employeeEmail = "employee-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Eli", "Employee");
        String employeeId = findEmployeeId(admin, employeeEmail);

        String otherManagerEmail = "other-" + admin.slug() + "@example.com";
        Session otherManager = createTenantUserWithRole(
                POSTGRES, admin, otherManagerEmail, "MANAGER", "Ola", "Other");

        ResponseEntity<JsonNode> team = exchange(
                HttpMethod.POST, "/api/v1/org/teams",
                Map.of("teamCode", "TEAM1", "teamName", "Team One",
                        "leadEmployeeId", leadEmployeeId),
                admin.token());
        assertThat(team.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String teamId = team.getBody().get("teamId").asString();
        ResponseEntity<JsonNode> member = exchange(
                HttpMethod.POST, "/api/v1/org/teams/" + teamId + "/members",
                Map.of("employeeId", employeeId, "role", "MEMBER"),
                admin.token());
        assertThat(member.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String leaveTypeId = createLeaveType(admin, "CL", "Casual Leave", true)
                .get("leaveTypeId").asString();
        String policyId = createLeavePolicy(admin, leaveTypeId, new BigDecimal("12.00"),
                false, null, null).get("leavePolicyId").asString();

        ResponseEntity<JsonNode> workflow = updateWorkflow(admin, policyId, List.of(
                stage(1, "Team lead approval", "TEAM_LEAD"),
                stage(2, "HR approval", "HR")));
        assertThat(workflow.getStatusCode()).isEqualTo(HttpStatus.OK);

        LocalDate date = nextWorkingDay();
        String requestId = requestId(applyLeave(
                employee, leaveTypeId, date, date, false, null, "Team lead route"));

        ResponseEntity<JsonNode> detail = exchange(
                HttpMethod.GET, "/api/v1/leave/requests/" + requestId, null, employee.token());
        assertThat(detail.getBody().get("request").get("currentStageOrder").asInt()).isEqualTo(1);
        assertThat(detail.getBody().get("request").get("currentStageName").asString())
                .isEqualTo("Team lead approval");

        // The team lead sees the team member's pending request in the team list.
        ResponseEntity<JsonNode> leadList = exchange(
                HttpMethod.GET, "/api/v1/leave/requests?status=PENDING", null, lead.token());
        assertThat(leadList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(leadList.getBody().get("content").findValuesAsString("leaveRequestId"))
                .contains(requestId);

        // A manager who is not the team lead cannot review the request.
        ResponseEntity<JsonNode> notLead = approveLeave(otherManager, requestId, "Not my team");
        assertThat(notLead.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // The team lead sees canReview=true and approves the stage.
        ResponseEntity<JsonNode> leadDetail = exchange(
                HttpMethod.GET, "/api/v1/leave/requests/" + requestId, null, lead.token());
        assertThat(leadDetail.getBody().get("request").get("canReview").asBoolean()).isTrue();
        ResponseEntity<JsonNode> leadApprove = approveLeave(lead, requestId, "Lead ok");
        assertThat(leadApprove.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(leadApprove.getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
        assertThat(leadApprove.getBody().get("request").get("currentStageOrder").asInt())
                .isEqualTo(2);
        assertThat(leadApprove.getBody().get("request").get("currentStageName").asString())
                .isEqualTo("HR approval");

        ResponseEntity<JsonNode> hrApprove = approveLeave(admin, requestId, "HR final");
        assertThat(hrApprove.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(hrApprove.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");

        // WF-LEAVE-003: employee without a manager skips the unassigned manager
        // stage and starts at the HR stage.
        ResponseEntity<JsonNode> managerFirst = updateWorkflow(admin, policyId, List.of(
                stage(1, "Reporting manager approval", "MANAGER"),
                stage(2, "HR approval", "HR")));
        assertThat(managerFirst.getStatusCode()).isEqualTo(HttpStatus.OK);
        LocalDate secondDate = nextWorkingDay().plusDays(7);
        String secondRequestId = requestId(applyLeave(
                employee, leaveTypeId, secondDate, secondDate, false, null, "No manager"));
        ResponseEntity<JsonNode> secondDetail = exchange(
                HttpMethod.GET, "/api/v1/leave/requests/" + secondRequestId, null,
                employee.token());
        assertThat(secondDetail.getBody().get("request").get("currentStageOrder").asInt())
                .isEqualTo(2);
        assertThat(secondDetail.getBody().get("request").get("currentStageName").asString())
                .isEqualTo("HR approval");
        ResponseEntity<JsonNode> secondApprove = approveLeave(admin, secondRequestId, "HR direct");
        assertThat(secondApprove.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondApprove.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
    }

    @Test
    void orgChartIsScopedForManagersAndTenantWideForHr() {
        Session admin = registerAndLogin("chartrt");
        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "MANAGER", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String reportEmail = "report-" + admin.slug() + "@example.com";
        createTenantUserWithRole(POSTGRES, admin, reportEmail, "EMPLOYEE",
                "Ravi", "Report", managerEmployeeId);
        String reportEmployeeId = findEmployeeId(admin, reportEmail);
        String unrelatedEmail = "unrelated-" + admin.slug() + "@example.com";
        createTenantUserWithRole(POSTGRES, admin, unrelatedEmail, "EMPLOYEE",
                "Uma", "Unrelated");
        String unrelatedEmployeeId = findEmployeeId(admin, unrelatedEmail);

        ResponseEntity<JsonNode> adminChart = exchange(
                HttpMethod.GET, "/api/v1/org/chart", null, admin.token());
        assertThat(adminChart.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminChart.getBody().findValuesAsString("employeeId"))
                .contains(managerEmployeeId, reportEmployeeId, unrelatedEmployeeId);

        ResponseEntity<JsonNode> managerChart = exchange(
                HttpMethod.GET, "/api/v1/org/chart", null, manager.token());
        assertThat(managerChart.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> visible = managerChart.getBody().findValuesAsString("employeeId");
        assertThat(visible).contains(managerEmployeeId, reportEmployeeId);
        assertThat(visible).doesNotContain(unrelatedEmployeeId);
        JsonNode root = managerChart.getBody().get(0);
        assertThat(root.get("employeeId").asString()).isEqualTo(managerEmployeeId);
        assertThat(root.get("children").get(0).get("employeeId").asString())
                .isEqualTo(reportEmployeeId);

        ResponseEntity<JsonNode> outOfScope = exchange(
                HttpMethod.GET, "/api/v1/org/chart?rootEmployeeId=" + unrelatedEmployeeId,
                null, manager.token());
        assertThat(outOfScope.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private ResponseEntity<JsonNode> updateWorkflow(
            Session admin, String policyId, List<Map<String, Object>> stages) {
        Map<String, Object> body = new HashMap<>();
        body.put("stages", stages);
        return exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId + "/workflow",
                body,
                admin.token());
    }

    private Map<String, Object> stage(int order, String name, String approverType) {
        Map<String, Object> stage = new HashMap<>();
        stage.put("stageOrder", order);
        stage.put("stageName", name);
        stage.put("approverType", approverType);
        stage.put("approverConfig", Map.of());
        stage.put("isMandatory", true);
        stage.put("escalationHours", 24);
        stage.put("autoApproveOnEscalation", false);
        return stage;
    }
}
