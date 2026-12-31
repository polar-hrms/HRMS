package com.polar.hrms.report;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.att.AttendanceITSupport;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M9-01: reports catalogue, per-report data, filters, manager team scope,
 * tenant isolation, date range cap and permission denial.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ReportsIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void catalogueAndEachReportAreAvailableToAdmin() {
        Session admin = registerAndLogin("reports-hub");
        String employeeId = createEmployee(
                admin, "reports-" + admin.slug() + "@example.com", "Rita", "Report");
        LocalDate today = LocalDate.now();
        assertThat(exchange(
                HttpMethod.POST, "/api/v1/attendance",
                Map.of("employeeId", employeeId, "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> catalogue = exchange(
                HttpMethod.GET, "/api/v1/reports", null, admin.token());
        assertThat(catalogue.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> codes = new ArrayList<>();
        for (JsonNode item : catalogue.getBody()) {
            codes.add(item.get("code").asString());
        }
        assertThat(codes).containsExactlyInAnyOrder(
                "HEADCOUNT", "JOINING_LEAVING", "ATTENDANCE_REGISTER",
                "LEAVE_UTILISATION", "OVERTIME", "REGULARIZATION",
                "SHIFT_ROSTER", "DOCUMENT_EXPIRY", "AUDIT");

        String range = "from=" + today.minusDays(30) + "&to=" + today;
        for (String code : codes) {
            ResponseEntity<JsonNode> report = exchange(
                    HttpMethod.GET,
                    "/api/v1/reports/" + code + "?from=" + today.minusDays(30)
                            + "&to=" + today,
                    null, admin.token());
            assertThat(report.getStatusCode()).as(code).isEqualTo(HttpStatus.OK);
            assertThat(report.getBody().get("code").asString()).isEqualTo(code);
        }

        ResponseEntity<JsonNode> headcount = exchange(
                HttpMethod.GET,
                "/api/v1/reports/HEADCOUNT?q=rita&" + range,
                null, admin.token());
        assertThat(headcount.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(headcount.getBody().get("content")).hasSize(1);
        assertThat(headcount.getBody().get("content").get(0)
                .get("employeeId").asString()).isEqualTo(employeeId);
        assertThat(headcount.getBody().get("content").get(0)
                .get("employmentStatus").asString()).isEqualTo("ACTIVE");

        ResponseEntity<JsonNode> register = exchange(
                HttpMethod.GET,
                "/api/v1/reports/ATTENDANCE_REGISTER?status=ABSENT&" + range,
                null, admin.token());
        assertThat(register.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(register.getBody().get("content")).hasSize(1);
        assertThat(register.getBody().get("content").get(0)
                .get("attendanceDate").asString()).isEqualTo(today.toString());

        ResponseEntity<JsonNode> tooWide = exchange(
                HttpMethod.GET,
                "/api/v1/reports/HEADCOUNT?from=2020-01-01&to=2022-01-01",
                null, admin.token());
        assertThat(tooWide.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> unknown = exchange(
                HttpMethod.GET, "/api/v1/reports/UNKNOWN", null, admin.token());
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void managerSeesOnlyTeamAndEmployeeIsDenied() {
        Session admin = registerAndLogin("reports-scope");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "manager-" + admin.slug() + "@example.com",
                "MANAGER", "Team", "Manager");
        String managerEmployeeId = findEmployeeId(admin, manager.email());
        String reportId = createEmployeeReportingTo(
                admin, managerEmployeeId,
                "report-" + admin.slug() + "@example.com", "Direct", "Report");
        String unrelatedId = createEmployee(
                admin, "unrelated-" + admin.slug() + "@example.com",
                "Unrelated", "Employee");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "plain-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Plain", "Employee");

        ResponseEntity<JsonNode> managerReport = exchange(
                HttpMethod.GET, "/api/v1/reports/HEADCOUNT", null, manager.token());
        assertThat(managerReport.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> ids = new ArrayList<>();
        for (JsonNode row : managerReport.getBody().get("content")) {
            ids.add(row.get("employeeId").asString());
        }
        assertThat(ids).contains(reportId);
        assertThat(ids).doesNotContain(unrelatedId);
        assertThat(ids).doesNotContain(managerEmployeeId);

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.GET, "/api/v1/reports/HEADCOUNT", null, employee.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> deniedCatalogue = exchange(
                HttpMethod.GET, "/api/v1/reports", null, employee.token());
        assertThat(deniedCatalogue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deniedCatalogue.getBody()).isEmpty();
    }

    @Test
    void reportsAreTenantIsolated() {
        Session first = registerAndLogin("reports-a");
        Session second = registerAndLogin("reports-b");
        String firstEmployee = createEmployee(
                first, "a-" + first.slug() + "@example.com", "Amy", "First");
        String secondEmployee = createEmployee(
                second, "b-" + second.slug() + "@example.com", "Ben", "Second");

        ResponseEntity<JsonNode> secondReport = exchange(
                HttpMethod.GET, "/api/v1/reports/HEADCOUNT", null, second.token());
        assertThat(secondReport.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> ids = new ArrayList<>();
        for (JsonNode row : secondReport.getBody().get("content")) {
            ids.add(row.get("employeeId").asString());
        }
        assertThat(ids).contains(secondEmployee);
        assertThat(ids).doesNotContain(firstEmployee);
    }
}
