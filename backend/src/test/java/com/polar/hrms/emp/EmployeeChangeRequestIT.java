package com.polar.hrms.emp;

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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-05: employee profile change request workflow.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeChangeRequestIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void employeeSubmitsHrApprovesOrRejectsWithHistoryAuditAndIsolation() {
        JdbcTemplate jdbcTemplate = ownerJdbcTemplate(POSTGRES);
        Session admin = registerAndLogin("change-req");
        String employeeEmail = "change-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Cara", "Change");
        String employeeId = findEmployeeId(admin, employeeEmail);
        linkTenantUser(jdbcTemplate, admin.tenantId(), employeeEmail, employeeId);

        ResponseEntity<JsonNode> submitted = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "personalEmail", "newValue", "cara.new@example.com",
                        "reason", "Correct personal email"),
                employee.token());
        assertThat(submitted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(submitted.getBody().get("status").asString()).isEqualTo("PENDING");
        String requestId = submitted.getBody().get("changeRequestId").asString();

        // Employee does not have reviewer permission.
        ResponseEntity<JsonNode> employeeApprove = exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/approve",
                Map.of("remarks", "self"), employee.token());
        assertThat(employeeApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> employeeQueue = exchange(HttpMethod.GET,
                "/api/v1/employee-change-requests", null, employee.token());
        assertThat(employeeQueue.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> employeeReject = exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/reject",
                Map.of("remarks", "self"), employee.token());
        assertThat(employeeReject.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> queue = exchange(HttpMethod.GET,
                "/api/v1/employee-change-requests?status=PENDING", null, admin.token());
        assertThat(queue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(queue.getBody().valueStream().anyMatch(row ->
                requestId.equals(row.get("changeRequestId").asString()))).isTrue();

        ResponseEntity<JsonNode> approved = exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/approve",
                Map.of("remarks", "Verified"), admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");

        ResponseEntity<JsonNode> detail = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, null, admin.token());
        assertThat(detail.getBody().get("personalEmail").asString())
                .isEqualTo("cara.new@example.com");
        Boolean history = jdbcTemplate.queryForObject("""
                SELECT count(*) > 0 FROM polar_emp.emp_employee_lifecycle_events
                WHERE tenant_id = ? AND employee_id = ? AND event_type = 'PERSONAL_DETAILS'
                """, Boolean.class, admin.tenantId(), UUID.fromString(employeeId));
        assertThat(history).isTrue();
        Boolean audit = jdbcTemplate.queryForObject("""
                SELECT count(*) >= 2 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND entity_id = ?
                  AND action IN ('EMPLOYEE_CHANGE_REQUEST_CREATED','EMPLOYEE_CHANGE_REQUEST_APPROVED')
                """, Boolean.class, admin.tenantId(), UUID.fromString(requestId));
        Boolean notified = jdbcTemplate.queryForObject("""
                SELECT count(*) > 0 FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(audit).isTrue();
        assertThat(notified).isTrue();

        // Reject leaves the employee unchanged.
        ResponseEntity<JsonNode> second = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "contactNumber", "newValue", "+91 90000 12345"),
                employee.token());
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondId = second.getBody().get("changeRequestId").asString();
        ResponseEntity<JsonNode> rejected = exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + secondId + "/reject",
                Map.of("remarks", "Insufficient proof"), admin.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("status").asString()).isEqualTo("REJECTED");
        ResponseEntity<JsonNode> afterReject = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, null, admin.token());
        assertThat(afterReject.getBody().get("contactNumber").asString())
                .isNotEqualTo("+91 90000 12345");

        // A requester cannot approve their own HR-raised request.
        ResponseEntity<JsonNode> hrRaised = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "qualification", "newValue", "B.Tech"),
                admin.token());
        assertThat(hrRaised.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String hrRaisedId = hrRaised.getBody().get("changeRequestId").asString();
        ResponseEntity<JsonNode> selfApprove = exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + hrRaisedId + "/approve",
                Map.of(), admin.token());
        assertThat(selfApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfApprove.getBody().get("code").asString())
                .isEqualTo("SELF_APPROVAL_FORBIDDEN");

        // Another tenant cannot list, approve or create for tenant A's employee.
        Session other = registerAndLogin("change-other");
        ResponseEntity<JsonNode> otherQueue = exchange(HttpMethod.GET,
                "/api/v1/employee-change-requests", null, other.token());
        assertThat(otherQueue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherQueue.getBody().size()).isZero();
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/approve",
                Map.of(), other.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "qualification", "newValue", "M.Sc"), other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/reject",
                Map.of("remarks", "cross tenant"), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/employee-change-requests/" + requestId + "/cancel",
                Map.of(), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/change-requests",
                null, other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private void linkTenantUser(JdbcTemplate jdbcTemplate, UUID tenantId, String email, String employeeId) {
        UUID userId = jdbcTemplate.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, tenantId, email);
        jdbcTemplate.update("UPDATE polar_emp.emp_employees SET tenant_user_id = ? WHERE employee_id = ?",
                userId, UUID.fromString(employeeId));
    }
}
