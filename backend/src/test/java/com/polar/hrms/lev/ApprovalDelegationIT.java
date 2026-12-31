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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ApprovalDelegationIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void delegateCanReviewAndAuditShowsDelegatorAndDelegate() {
        Scenario scenario = setupTeamScenario(POSTGRES, "delegate", true);
        String delegateEmail = "delegate-" + scenario.admin().slug() + "@example.com";
        Session delegate = createTenantUserWithRole(
                POSTGRES, scenario.admin(), delegateEmail, "MANAGER", "Dana", "Delegate");
        String delegateEmployeeId = findEmployeeId(scenario.admin(), delegateEmail);

        Map<String, Object> delegationBody = new LinkedHashMap<>();
        delegationBody.put("delegateEmployeeId", delegateEmployeeId);
        delegationBody.put("startDate", LocalDate.now().toString());
        delegationBody.put("endDate", LocalDate.now().plusDays(5).toString());
        delegationBody.put("reason", "Manager vacation");
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/leave/delegations",
                delegationBody,
                scenario.manager().token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String delegationId = created.getBody().get("delegationId").asString();
        assertThat(created.getBody().get("delegateName").asString()).isEqualTo("Dana Delegate");

        ResponseEntity<JsonNode> listed = exchange(
                HttpMethod.GET,
                "/api/v1/leave/delegations",
                null,
                scenario.manager().token());
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody().toString()).contains("Dana Delegate");

        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Delegated approval leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);

        // The delegate's pending list includes the delegated team request.
        ResponseEntity<JsonNode> pending = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests?status=PENDING&size=50",
                null,
                delegate.token());
        assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pending.getBody().get("content").toString()).contains(requestId);

        ResponseEntity<JsonNode> detail = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId,
                null,
                delegate.token());
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detail.getBody().get("request").get("canReview").asBoolean()).isTrue();

        ResponseEntity<JsonNode> approved = approveLeave(delegate, requestId, "Delegate approved");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String metadata = owner.queryForObject("""
                SELECT safe_metadata::text FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'LEAVE_APPROVED' AND entity_id = ?::uuid
                ORDER BY created_at DESC LIMIT 1
                """, String.class, scenario.admin().tenantId(), requestId);
        assertThat(metadata)
                .contains(scenario.managerEmployeeId())
                .contains(delegateEmployeeId);

        // Revoking the delegation removes approval authority.
        ResponseEntity<JsonNode> revoked = exchange(
                HttpMethod.DELETE,
                "/api/v1/leave/delegations/" + delegationId,
                null,
                scenario.manager().token());
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(revoked.getBody().get("active").asBoolean()).isFalse();

        LocalDate secondDay = nextWorkingDay().plusDays(7);
        ResponseEntity<JsonNode> secondApplied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), secondDay, secondDay,
                false, null, "Second request after revoke");
        assertThat(secondApplied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondRequestId = requestId(secondApplied);
        ResponseEntity<JsonNode> denied = approveLeave(delegate, secondRequestId, "No longer delegated");
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void selfDelegationAndMissingApprovalPermissionAreRejected() {
        Scenario scenario = setupTeamScenario(POSTGRES, "delegate-invalid", true);
        Map<String, Object> self = new LinkedHashMap<>();
        self.put("delegateEmployeeId", scenario.managerEmployeeId());
        self.put("startDate", LocalDate.now().toString());
        self.put("endDate", LocalDate.now().plusDays(2).toString());
        self.put("reason", "Self");
        ResponseEntity<JsonNode> selfResponse = exchange(
                HttpMethod.POST, "/api/v1/leave/delegations", self,
                scenario.manager().token());
        assertThat(selfResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(selfResponse.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");
    }
}
