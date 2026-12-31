package com.polar.hrms.approval;

import com.polar.hrms.lev.LeaveITSupport;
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
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M8-02: unified pending approvals inbox and manager scope.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ApprovalInboxIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void aggregatesPendingLeaveAndScopesManagerInboxToTeam() {
        Session admin = registerAndLogin("approval-inbox");
        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "MANAGER", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String employeeEmail = "employee-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Eli", "Employee",
                managerEmployeeId);
        String employeeId = findEmployeeId(admin, employeeEmail);
        String otherEmail = "other-" + admin.slug() + "@example.com";
        Session other = createTenantUserWithRole(
                POSTGRES, admin, otherEmail, "EMPLOYEE", "Omar", "Other");

        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(admin, leaveTypeId, new BigDecimal("12.00"), true, null, null);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                employee, leaveTypeId, day, day, false, null, "Team leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> otherApplied = applyLeave(
                other, leaveTypeId, day, day, false, null, "Other leave");
        assertThat(otherApplied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> managerInbox = exchange(HttpMethod.GET,
                "/api/v1/approvals/pending", null, manager.token());
        assertThat(managerInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(managerInbox.getBody().get("counts").get("leave").asLong())
                .isGreaterThanOrEqualTo(1);
        JsonNode managerItems = managerInbox.getBody().get("items");
        assertThat(managerItems.valueStream().anyMatch(item ->
                "LEAVE".equals(item.get("type").asString())
                        && employeeId.equals(item.get("employeeId").asString())
                        && "/dashboard/leave/approvals".equals(
                                item.get("deepLink").asString()))).isTrue();
        assertThat(managerItems.valueStream().noneMatch(item ->
                "LEAVE".equals(item.get("type").asString())
                        && "Other".equals(item.get("employeeName").asString()))).isTrue();

        ResponseEntity<JsonNode> adminInbox = exchange(HttpMethod.GET,
                "/api/v1/approvals/pending?type=LEAVE&sort=type&direction=asc&page=0&size=5",
                null, admin.token());
        assertThat(adminInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminInbox.getBody().get("items").valueStream().allMatch(item ->
                "LEAVE".equals(item.get("type").asString()))).isTrue();
        assertThat(adminInbox.getBody().get("size").asInt()).isEqualTo(5);
        assertThat(adminInbox.getBody().get("counts").get("total").asLong())
                .isGreaterThanOrEqualTo(2);

        ResponseEntity<JsonNode> forbidden = exchange(HttpMethod.GET,
                "/api/v1/approvals/pending", null, employee.token());
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> forbiddenType = exchange(HttpMethod.GET,
                "/api/v1/approvals/pending?type=LEAVE", null, employee.token());
        assertThat(forbiddenType.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Another tenant's inbox never exposes tenant A's pending items.
        Session otherAdmin = registerAndLogin("approval-other");
        ResponseEntity<JsonNode> otherInbox = exchange(HttpMethod.GET,
                "/api/v1/approvals/pending", null, otherAdmin.token());
        assertThat(otherInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherInbox.getBody().get("counts").get("total").asLong()).isZero();
        assertThat(otherInbox.getBody().get("items").size()).isZero();
        assertThat(otherInbox.getBody().get("counts").get("leave").asLong()).isZero();
        assertThat(otherInbox.getBody().get("items").valueStream().noneMatch(item ->
                employeeId.equals(item.get("employeeId").asString()))).isTrue();
    }
}
