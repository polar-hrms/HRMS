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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class Phase13WorkflowIT extends LeaveITSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17")
                    .withDatabaseName("phase13_workflow")
                    .withUsername("postgres")
                    .withPassword("postgres");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void hrOverrideAtManagerStageWritesTheDeductionOnlyAfterTheFinalStage() {
        Scenario scenario = setupTeamScenario(POSTGRES, "wf", false);
        ResponseEntity<JsonNode> type = exchange(
                HttpMethod.POST,
                "/api/v1/leave/types",
                Map.of(
                        "leaveTypeCode", "AL",
                        "leaveTypeName", "Annual Leave",
                        "paid", true,
                        "active", true),
                scenario.admin().token());
        assertThat(type.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String annualTypeId = type.getBody().get("leaveTypeId").asString();
        String policyId = createPolicyWithHrStage(
                scenario.admin(), annualTypeId);

        ResponseEntity<JsonNode> workflow = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies/" + policyId + "/workflow",
                null,
                scenario.admin().token());
        assertThat(workflow.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(workflow.getBody().get("stages")).hasSize(2);

        LocalDate date = nextWorkingDay();
        String requestId = requestId(applyLeave(
                scenario.employee(),
                annualTypeId,
                date,
                date,
                false,
                null,
                "Phase 13 multi-stage"));

        // HR administrators may override the manager stage. The request still
        // moves to the HR stage, and only the final stage deducts the balance.
        ResponseEntity<JsonNode> hrOverride = approveLeave(
                scenario.admin(), requestId, "HR override at manager stage");
        assertThat(hrOverride.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(hrOverride.getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
        assertThat(hrOverride.getBody().get("approvals")).hasSize(1);
        assertThat(hrOverride.getBody().get("approvals").get(0).get("action").asString())
                .isEqualTo("OVERRIDE");
        assertThat(deductionCount(scenario, annualTypeId, date.getYear())).isZero();

        ResponseEntity<JsonNode> hrApproval = approveLeave(
                scenario.admin(), requestId, "HR final");
        assertThat(hrApproval.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(hrApproval.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        assertThat(hrApproval.getBody().get("approvals")).hasSize(2);
        assertThat(deductionCount(scenario, annualTypeId, date.getYear())).isEqualTo(1);
    }

    @Test
    void lineManagerCannotRejectAtHrStage() {
        Scenario scenario = setupTeamScenario(POSTGRES, "rejhr", false);
        String typeId = createLeaveType(
                scenario.admin(), "AL", "Annual Leave", true).get("leaveTypeId").asString();
        createPolicyWithHrStage(scenario.admin(), typeId);
        LocalDate date = nextWorkingDay();
        String requestId = requestId(applyLeave(
                scenario.employee(), typeId, date, date, false, null, "HR stage reject"));

        assertThat(approveLeave(scenario.manager(), requestId, "Manager ok").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> rejected =
                rejectLeave(scenario.manager(), requestId, "Manager at HR stage");
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rejected.getBody().get("code").asString())
                .isEqualTo("LEAVE_STAGE_NOT_ASSIGNED");

        ResponseEntity<JsonNode> adminReject =
                rejectLeave(scenario.admin(), requestId, "HR final reject");
        assertThat(adminReject.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminReject.getBody().get("request").get("status").asString())
                .isEqualTo("REJECTED");
    }

    @Test
    void customRoleWithReadAndApproveCannotOverrideStage() {
        Scenario scenario = setupTeamScenario(POSTGRES, "ovr", false);
        String typeId = createLeaveType(
                scenario.admin(), "AL", "Annual Leave", true).get("leaveTypeId").asString();
        createPolicyWithHrStage(scenario.admin(), typeId);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String roleCode = "CUSTOM_APPROVER_" + scenario.admin().slug().toUpperCase();
        UUID roleId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_iam.iam_roles
                    (role_id, tenant_id, code, name, created_by, updated_by)
                VALUES (?, NULL, ?, 'Custom Approver', ?, ?)
                """, roleId, roleCode, SYSTEM_ACTOR, SYSTEM_ACTOR);
        owner.update("""
                INSERT INTO polar_iam.iam_role_permissions
                    (role_permission_id, role_id, permission_id, created_by, updated_by)
                SELECT gen_random_uuid(), ?, permission_id, ?, ?
                FROM polar_iam.iam_permissions
                WHERE code IN ('LEAVE_REQUEST_READ', 'LEAVE_REQUEST_APPROVE',
                               'LEAVE_TYPE_READ', 'LEAVE_POLICY_READ')
                """, roleId, SYSTEM_ACTOR, SYSTEM_ACTOR);

        String customEmail = "custom-" + scenario.admin().slug() + "@example.com";
        Session custom = createTenantUserWithRole(
                POSTGRES, scenario.admin(), customEmail, roleCode, "Cora", "Custom");

        LocalDate date = nextWorkingDay();
        String requestId = requestId(applyLeave(
                scenario.employee(), typeId, date, date, false, null, "Override check"));

        ResponseEntity<JsonNode> overrideAttempt =
                approveLeave(custom, requestId, "Custom override at manager stage");
        assertThat(overrideAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(overrideAttempt.getBody().get("code").asString())
                .isEqualTo("LEAVE_STAGE_NOT_ASSIGNED");

        assertThat(approveLeave(scenario.manager(), requestId, "Manager ok").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> hrOverrideAttempt =
                approveLeave(custom, requestId, "Custom override at HR stage");
        assertThat(hrOverrideAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void legacyRequestWithInactiveTypeFailsClosedOnReject() {
        Scenario scenario = setupTeamScenario(POSTGRES, "legacyrej", false);
        String typeId = createLeaveType(
                scenario.admin(), "AL", "Annual Leave", true).get("leaveTypeId").asString();
        createPolicyWithHrStage(scenario.admin(), typeId);
        LocalDate date = nextWorkingDay();
        String requestId = requestId(applyLeave(
                scenario.employee(), typeId, date, date, false, null, "Legacy reject guard"));

        assertThat(approveLeave(scenario.manager(), requestId, "Manager ok").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        owner.update(
                "UPDATE polar_lev.lev_leave_requests "
                        + "SET workflow_id = NULL, current_stage_order = NULL "
                        + "WHERE leave_request_id = ?::uuid",
                requestId);
        owner.update(
                "UPDATE polar_lev.lev_leave_types "
                        + "SET is_active = FALSE, status = 0 "
                        + "WHERE leave_type_id = ?::uuid",
                typeId);

        ResponseEntity<JsonNode> rejected =
                rejectLeave(scenario.manager(), requestId, "Wrong-stage legacy reject");
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rejected.getBody().get("code").asString())
                .isEqualTo("LEAVE_STAGE_NOT_ASSIGNED");

        // Fail closed for every caller while stages cannot be resolved.
        ResponseEntity<JsonNode> adminReject =
                rejectLeave(scenario.admin(), requestId, "Admin legacy reject");
        assertThat(adminReject.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(adminReject.getBody().get("code").asString())
                .isEqualTo("LEAVE_STAGE_NOT_ASSIGNED");
    }

    private String createPolicyWithHrStage(
            Session admin, String leaveTypeId) {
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

    private long deductionCount(
            Scenario scenario, String leaveTypeId, int year) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Long count = owner.queryForObject("""
                SELECT count(*) FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND balance_year = ?
                  AND entry_type = 'DEDUCTION'
                """,
                Long.class,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                leaveTypeId,
                year);
        return count == null ? 0 : count;
    }
}
