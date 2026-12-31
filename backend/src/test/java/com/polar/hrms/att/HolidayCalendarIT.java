package com.polar.hrms.att;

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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class HolidayCalendarIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void resolvesStateBranchEstablishmentAndGlobalCalendarsPerEmployee() {
        Session admin = registerAndLogin("holiday-calendar");
        Session otherTenant = registerAndLogin("holiday-other");
        LocalDate base = LocalDate.now().minusDays(3);
        LocalDate globalDate = base;
        LocalDate stateDate = base.plusDays(1);
        LocalDate branchDate = base.plusDays(2);
        LocalDate establishmentDate = base.plusDays(3);
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET plan_id = (SELECT plan_id FROM polar_sys.sys_subscription_plans
                               WHERE code = 'ENTERPRISE')
                WHERE tenant_id = ?
                """, admin.tenantId());

        String establishmentTypeId = exchange(
                HttpMethod.POST,
                "/api/v1/org/establishment-types",
                Map.of("code", "PLANT", "name", "Plant"),
                admin.token()).getBody().get("establishmentTypeId").asString();

        String branchA = createBranch(admin, "HYD-A", "Hyderabad A", "Telangana",
                establishmentTypeId);
        String branchB = createBranch(admin, "BLR-B", "Bengaluru B", "Karnataka", null);
        String locationA = createLocation(admin, branchA, "HYD-A-LOC", "Hyderabad Location");
        String locationB = createLocation(admin, branchB, "BLR-B-LOC", "Bengaluru Location");
        String employeeA = createEmployeeAt(admin, locationA, "a@example.com");
        String employeeB = createEmployeeAt(admin, locationB, "b@example.com");

        assertCreated(postHoliday(admin, globalDate, "Global Day", Map.of()));
        assertCreated(postHoliday(admin, stateDate, "Telangana Day",
                Map.of("applicableState", "Telangana")));
        assertCreated(postHoliday(admin, branchDate, "Bengaluru Branch Day",
                Map.of("applicableBranchId", branchB)));
        assertCreated(postHoliday(admin, establishmentDate, "Plant Day",
                Map.of("applicableEstablishmentTypeId", establishmentTypeId)));
        // A more specific holiday may coexist with a tenant-wide holiday on the same date.
        assertCreated(postHoliday(admin, globalDate, "Hyderabad Location Day",
                Map.of("applicableWorkLocationId", locationA)));

        assertThat(holidayDays(admin, employeeA, globalDate)).isEqualTo(1);
        assertThat(holidayDays(admin, employeeB, globalDate)).isEqualTo(1);

        // State holiday applies only to employees in branches of that state.
        assertThat(holidayDays(admin, employeeA, stateDate)).isEqualTo(1);
        assertThat(holidayDays(admin, employeeB, stateDate)).isZero();

        // Branch holiday applies only to employees at that branch.
        assertThat(holidayDays(admin, employeeB, branchDate)).isEqualTo(1);
        assertThat(holidayDays(admin, employeeA, branchDate)).isZero();

        // Establishment-type holiday applies only to branches of that type.
        assertThat(holidayDays(admin, employeeA, establishmentDate)).isEqualTo(1);
        assertThat(holidayDays(admin, employeeB, establishmentDate)).isZero();

        // Cross-tenant isolation: tenant B cannot see tenant A's holidays.
        ResponseEntity<JsonNode> otherList = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/holidays?from=" + base + "&to=" + establishmentDate,
                null,
                otherTenant.token());
        assertThat(otherList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherList.getBody().size()).isZero();

        ResponseEntity<JsonNode> otherCreate = postHoliday(
                otherTenant, globalDate, "Other Tenant Day", Map.of());
        assertThat(otherCreate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private ResponseEntity<JsonNode> postHoliday(
            Session session, LocalDate date, String name, Map<String, Object> scope) {
        Map<String, Object> body = new HashMap<>(scope);
        body.put("holidayDate", date.toString());
        body.put("holidayName", name);
        return exchange(HttpMethod.POST, "/api/v1/attendance/holidays", body, session.token());
    }

    private void assertCreated(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private String createBranch(
            Session session,
            String code,
            String name,
            String state,
            String establishmentTypeId) {
        Map<String, Object> body = new HashMap<>();
        body.put("branchCode", code);
        body.put("branchName", name);
        body.put("state", state);
        if (establishmentTypeId != null) {
            body.put("establishmentTypeId", establishmentTypeId);
        }
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/org/branches", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("branchId").asString();
    }

    private String createLocation(
            Session session, String branchId, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/org/work-locations",
                Map.of(
                        "branchId", branchId,
                        "workLocationCode", code,
                        "workLocationName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("workLocationId").asString();
    }

    private String createEmployeeAt(Session session, String workLocationId, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Asha");
        body.put("lastName", "Rao");
        body.put("officialEmail", email);
        body.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        body.put("workLocationId", workLocationId);
        body.put("contactNumber", "+91 90000 00000");
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    private int holidayDays(Session session, String employeeId, LocalDate date) {
        ResponseEntity<JsonNode> summary = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + employeeId
                        + "&from=" + date + "&to=" + date,
                null,
                session.token());
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        return summary.getBody().get("holidayDays").asInt();
    }
}
