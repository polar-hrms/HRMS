package com.polar.hrms.org;

import com.polar.hrms.lev.LeaveITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M6-10 / GAP-M6-01: employee categories, establishment types, branch
 * labour-code fields, employee category assignment and category/state-aware
 * leave policy resolution with cross-tenant rejection.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "app.master.seed.enabled=true")
@Testcontainers
class LabourCodeConfigIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void configuresLabourCodeMastersAndResolvesPoliciesByCategoryAndState() {
        Session admin = registerAndLogin("labour");

        // Seeded defaults keep existing tenants usable.
        ResponseEntity<JsonNode> categories = exchange(
                HttpMethod.GET, "/api/v1/org/employee-categories", null, admin.token());
        assertThat(categories.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(categories.getBody().size()).isGreaterThanOrEqualTo(3);
        assertThat(categories.getBody().get(0).get("categoryCode").asString())
                .isEqualTo("PERMANENT");
        assertThat(categories.getBody().get(0).get("isDefault").asBoolean()).isTrue();
        ResponseEntity<JsonNode> types = exchange(
                HttpMethod.GET, "/api/v1/org/establishment-types", null, admin.token());
        assertThat(types.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(types.getBody().size()).isGreaterThanOrEqualTo(3);

        ResponseEntity<JsonNode> category = exchange(HttpMethod.POST,
                "/api/v1/org/employee-categories",
                Map.of("code", "APPRENTICE", "name", "Apprentice",
                        "description", "Trade apprentice"),
                admin.token());
        assertThat(category.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String categoryId = category.getBody().get("employeeCategoryId").asString();
        ResponseEntity<JsonNode> duplicateCategory = exchange(HttpMethod.POST,
                "/api/v1/org/employee-categories",
                Map.of("code", "APPRENTICE", "name", "Duplicate"),
                admin.token());
        assertThat(duplicateCategory.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<JsonNode> establishment = exchange(HttpMethod.POST,
                "/api/v1/org/establishment-types",
                Map.of("code", "CONTRACTOR", "name", "Contractor Establishment"),
                admin.token());
        assertThat(establishment.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String establishmentTypeId =
                establishment.getBody().get("establishmentTypeId").asString();
        ResponseEntity<JsonNode> duplicateType = exchange(HttpMethod.POST,
                "/api/v1/org/establishment-types",
                Map.of("code", "CONTRACTOR", "name", "Duplicate"),
                admin.token());
        assertThat(duplicateType.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<JsonNode> branch = exchange(HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", "HYD", "branchName", "Hyderabad Plant",
                        "state", "Telangana",
                        "establishmentTypeId", establishmentTypeId,
                        "workingConditions", "Standing permitted, rest breaks apply",
                        "exemptionFlags", "NIGHT_SHIFT_LIMIT_EXEMPT"),
                admin.token());
        assertThat(branch.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String branchId = branch.getBody().get("branchId").asString();
        assertThat(branch.getBody().get("establishmentTypeId").asString())
                .isEqualTo(establishmentTypeId);
        assertThat(branch.getBody().get("workingConditions").asString()).contains("Standing");
        assertThat(branch.getBody().get("exemptionFlags").asString())
                .contains("NIGHT_SHIFT_LIMIT_EXEMPT");

        ResponseEntity<JsonNode> location = exchange(HttpMethod.POST,
                "/api/v1/org/work-locations",
                Map.of("branchId", branchId,
                        "workLocationCode", "HYD-PLANT",
                        "workLocationName", "Hyderabad Plant Gate"),
                admin.token());
        assertThat(location.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String locationId = location.getBody().get("workLocationId").asString();

        // Apprentice employee with category.
        String apprenticeEmail = "apprentice-" + admin.slug() + "@example.com";
        Session apprentice = createTenantUserWithRole(
                POSTGRES, admin, apprenticeEmail, "EMPLOYEE", "App", "Rentice");
        String apprenticeId = findEmployeeId(admin, apprenticeEmail);
        ResponseEntity<JsonNode> updatedApprentice = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + apprenticeId,
                employeeBody(apprenticeEmail, locationId, categoryId), admin.token());
        assertThat(updatedApprentice.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updatedApprentice.getBody().get("employeeCategoryId").asString())
                .isEqualTo(categoryId);
        assertThat(updatedApprentice.getBody().get("employeeCategoryCode").asString())
                .isEqualTo("APPRENTICE");

        // Same branch, no category -> state policy applies.
        String stateEmail = "state-" + admin.slug() + "@example.com";
        Session stateEmployee = createTenantUserWithRole(
                POSTGRES, admin, stateEmail, "EMPLOYEE", "State", "Worker");
        String stateEmployeeId = findEmployeeId(admin, stateEmail);
        ResponseEntity<JsonNode> updatedState = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + stateEmployeeId,
                employeeBody(stateEmail, locationId, null), admin.token());
        assertThat(updatedState.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updatedState.getBody().get("employeeCategoryId").isNull()).isTrue();

        String leaveTypeId = createLeaveType(admin, "CL", "Casual Leave", true).get("leaveTypeId")
                .asString();

        // Default policy allows half-day.
        ResponseEntity<JsonNode> defaultPolicy = exchange(HttpMethod.POST,
                "/api/v1/leave/policies",
                policyBody(leaveTypeId, "12.00", true, null, null, null),
                admin.token());
        assertThat(defaultPolicy.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // State policy forbids half-day; category policy allows it.
        Map<String, Object> statePolicy = policyBody(leaveTypeId, "15.00", false, null, null, null);
        statePolicy.put("applicableState", "Telangana");
        ResponseEntity<JsonNode> stateCreated = exchange(HttpMethod.POST,
                "/api/v1/leave/policies", statePolicy, admin.token());
        assertThat(stateCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(stateCreated.getBody().get("applicableState").asString())
                .isEqualTo("Telangana");

        Map<String, Object> categoryPolicy = policyBody(
                leaveTypeId, "20.00", true, categoryId, null, null);
        ResponseEntity<JsonNode> categoryCreated = exchange(HttpMethod.POST,
                "/api/v1/leave/policies", categoryPolicy, admin.token());
        assertThat(categoryCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(categoryCreated.getBody().get("applicableEmployeeCategoryId").asString())
                .isEqualTo(categoryId);

        ResponseEntity<JsonNode> duplicatePolicy = exchange(HttpMethod.POST,
                "/api/v1/leave/policies", categoryPolicy, admin.token());
        assertThat(duplicatePolicy.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        LocalDate leaveDate = futureWorkingDay();
        ResponseEntity<JsonNode> stateApply = applyLeave(
                stateEmployee, leaveTypeId, leaveDate, leaveDate, true, "MORNING",
                "State policy blocks half-day");
        assertThat(stateApply.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(stateApply.getBody().get("code").asString())
                .isEqualTo("LEAVE_HALF_DAY_NOT_ALLOWED");

        ResponseEntity<JsonNode> apprenticeApply = applyLeave(
                apprentice, leaveTypeId, leaveDate, leaveDate, true, "MORNING",
                "Category policy allows half-day");
        assertThat(apprenticeApply.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Audits exist.
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer categoryAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'EMPLOYEE_CATEGORY_CREATED'
                """, Integer.class, admin.tenantId());
        Integer typeAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ESTABLISHMENT_TYPE_CREATED'
                """, Integer.class, admin.tenantId());
        assertThat(categoryAudit).isEqualTo(1);
        assertThat(typeAudit).isEqualTo(1);

        // Cross-tenant criterion ids are rejected.
        Session other = registerAndLogin("labour-b");
        ResponseEntity<JsonNode> crossCategory = exchange(HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", "BLR", "branchName", "Bengaluru Branch",
                        "establishmentTypeId", establishmentTypeId),
                other.token());
        assertThat(crossCategory.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        String otherTypeId = createLeaveType(other, "CL", "Casual Leave", true)
                .get("leaveTypeId").asString();
        ResponseEntity<JsonNode> crossPolicy = exchange(HttpMethod.POST,
                "/api/v1/leave/policies",
                policyBody(otherTypeId, "12.00", true, categoryId, null, null),
                other.token());
        assertThat(crossPolicy.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        Integer visibleCategories = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM polar_org.org_employee_categories", Integer.class);
        assertThat(visibleCategories).isZero();
    }

    private Map<String, Object> employeeBody(String email, String locationId, String categoryId) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Labour");
        body.put("lastName", "Worker");
        body.put("officialEmail", email);
        body.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        body.put("workLocationId", locationId);
        if (categoryId != null) {
            body.put("employeeCategoryId", categoryId);
        }
        return body;
    }

    private Map<String, Object> policyBody(
            String leaveTypeId,
            String entitlement,
            boolean halfDayAllowed,
            String categoryId,
            String establishmentTypeId,
            String state) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", new BigDecimal(entitlement));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", halfDayAllowed);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        if (categoryId != null) {
            body.put("applicableEmployeeCategoryId", categoryId);
        }
        if (establishmentTypeId != null) {
            body.put("applicableEstablishmentTypeId", establishmentTypeId);
        }
        if (state != null) {
            body.put("applicableState", state);
        }
        return body;
    }

    private LocalDate futureWorkingDay() {
        LocalDate date = LocalDate.now().plusDays(14);
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY
                || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plusDays(1);
        }
        return date;
    }
}
