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
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveTypePolicyIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void createAndListLeaveType() {
        Session admin = registerAndLogin("type-create");
        JsonNode created = createLeaveType(admin, "EL", "Earned Leave", true);

        assertThat(created.get("leaveTypeCode").asString()).isEqualTo("EL");
        assertThat(created.get("leaveTypeName").asString()).isEqualTo("Earned Leave");
        assertThat(created.get("paid").asBoolean()).isTrue();
        assertThat(created.get("active").asBoolean()).isTrue();

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET,
                "/api/v1/leave/types?activeOnly=true",
                null,
                admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).hasSize(1);
        assertThat(list.getBody().get(0).get("leaveTypeId").asString())
                .isEqualTo(created.get("leaveTypeId").asString());
    }

    @Test
    void duplicateLeaveTypeCodeIsRejected() {
        Session admin = registerAndLogin("type-duplicate");
        createLeaveType(admin, "SL", "Sick Leave", true);

        Map<String, Object> body = Map.of(
                "leaveTypeCode", "sl",
                "leaveTypeName", "Sick Leave Copy",
                "paid", true,
                "active", true);
        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/leave/types", body, admin.token());

        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("LEAVE_TYPE_CODE_DUPLICATE");
    }

    @Test
    void updateLeaveType() {
        Session admin = registerAndLogin("type-update");
        JsonNode created = createLeaveType(admin, "CL", "Casual Leave", true);
        String typeId = created.get("leaveTypeId").asString();

        Map<String, Object> body = Map.of(
                "leaveTypeCode", "CL",
                "leaveTypeName", "Casual Leave Updated",
                "paid", false,
                "description", "Updated description",
                "active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/types/" + typeId,
                body,
                admin.token());

        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("leaveTypeName").asString())
                .isEqualTo("Casual Leave Updated");
        assertThat(updated.getBody().get("paid").asBoolean()).isFalse();
    }

    @Test
    void deleteLeaveTypeWithoutPolicy() {
        Session admin = registerAndLogin("type-delete");
        JsonNode created = createLeaveType(admin, "CO", "Comp Off", false);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE,
                "/api/v1/leave/types/" + created.get("leaveTypeId").asString(),
                null,
                admin.token());

        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/leave/types", null, admin.token());
        assertThat(list.getBody()).isEmpty();
    }

    @Test
    void deleteLeaveTypeWithPolicyIsRejected() {
        Session admin = registerAndLogin("type-in-use");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        createLeavePolicy(
                admin,
                type.get("leaveTypeId").asString(),
                new BigDecimal("12.00"),
                true,
                null,
                null);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE,
                "/api/v1/leave/types/" + type.get("leaveTypeId").asString(),
                null,
                admin.token());

        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(deleted.getBody().get("code").asString())
                .isEqualTo("LEAVE_TYPE_IN_USE");
    }

    @Test
    void inactiveTypesAreExcludedFromActiveOnlyList() {
        Session admin = registerAndLogin("type-inactive");
        JsonNode created = createLeaveType(admin, "CL", "Casual Leave", true);
        Map<String, Object> body = Map.of(
                "leaveTypeCode", "CL",
                "leaveTypeName", "Casual Leave",
                "paid", true,
                "active", false);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/types/" + created.get("leaveTypeId").asString(),
                body,
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> activeOnly = exchange(
                HttpMethod.GET,
                "/api/v1/leave/types?activeOnly=true",
                null,
                admin.token());
        assertThat(activeOnly.getBody()).isEmpty();

        ResponseEntity<JsonNode> all = exchange(
                HttpMethod.GET, "/api/v1/leave/types", null, admin.token());
        assertThat(all.getBody()).hasSize(1);
    }

    @Test
    void createPolicyAndListByLeaveType() {
        Session admin = registerAndLogin("policy-create");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        JsonNode policy = createLeavePolicy(
                admin,
                type.get("leaveTypeId").asString(),
                new BigDecimal("18.00"),
                true,
                null,
                null);

        assertThat(policy.get("annualEntitlementDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("18.00"));
        assertThat(policy.get("accrualFrequency").asString()).isEqualTo("NONE");
        assertThat(policy.get("leaveTypeCode").asString()).isEqualTo("CL");

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies?leaveTypeId="
                        + type.get("leaveTypeId").asString(),
                null,
                admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).hasSize(1);
        assertThat(list.getBody().get(0).get("leavePolicyId").asString())
                .isEqualTo(policy.get("leavePolicyId").asString());
    }

    @Test
    void overlappingPolicyIsRejected() {
        Session admin = registerAndLogin("policy-overlap");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String typeId = type.get("leaveTypeId").asString();
        createLeavePolicy(
                admin, typeId, new BigDecimal("12.00"), true, null, null);

        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", typeId);
        body.put("annualEntitlementDays", new BigDecimal("10.00"));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusMonths(6).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/leave/policies", body, admin.token());

        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("LEAVE_POLICY_OVERLAP");
    }

    @Test
    void updatePolicyEntitlementAndDelete() {
        Session admin = registerAndLogin("policy-update");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String typeId = type.get("leaveTypeId").asString();
        JsonNode policy = createLeavePolicy(
                admin, typeId, new BigDecimal("12.00"), true, null, null);
        String policyId = policy.get("leavePolicyId").asString();

        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", typeId);
        body.put("annualEntitlementDays", new BigDecimal("15.00"));
        body.put("accrualFrequency", "YEARLY");
        body.put("carryForwardEnabled", true);
        body.put("maxCarryForwardDays", new BigDecimal("5.00"));
        body.put("maxConsecutiveDays", 10);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId,
                body,
                admin.token());

        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("annualEntitlementDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("15.00"));
        assertThat(updated.getBody().get("accrualFrequency").asString())
                .isEqualTo("YEARLY");
        assertThat(updated.getBody().get("maxConsecutiveDays").asInt())
                .isEqualTo(10);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE,
                "/api/v1/leave/policies/" + policyId,
                null,
                admin.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/leave/policies", null, admin.token());
        assertThat(list.getBody()).isEmpty();
    }

    @Test
    void employeeCanReadButNotWriteConfiguration() {
        Session admin = registerAndLogin("policy-rbac");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        createLeavePolicy(
                admin,
                type.get("leaveTypeId").asString(),
                new BigDecimal("12.00"),
                true,
                null,
                null);
        String email = "employee-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Eli", "Employee");

        ResponseEntity<JsonNode> types = exchange(
                HttpMethod.GET, "/api/v1/leave/types", null, employee.token());
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET, "/api/v1/leave/policies", null, employee.token());
        assertThat(types.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(policies.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> typeBody = Map.of(
                "leaveTypeCode", "SL",
                "leaveTypeName", "Sick Leave",
                "paid", true,
                "active", true);
        ResponseEntity<JsonNode> createType = exchange(
                HttpMethod.POST, "/api/v1/leave/types", typeBody, employee.token());
        ResponseEntity<JsonNode> createPolicy = exchange(
                HttpMethod.POST,
                "/api/v1/leave/policies",
                Map.of("leaveTypeId", type.get("leaveTypeId").asString()),
                employee.token());

        assertThat(createType.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(createPolicy.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
