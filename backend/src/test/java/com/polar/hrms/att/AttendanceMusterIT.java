package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M5-02: monthly muster roll status grid, manager scope, tenant
 * isolation, locked months and CSV export.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceMusterIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void musterGridMatchesRecordsAndLockedMonthIsReadable() {
        Session admin = registerAndLogin("muster-grid");
        String employeeId = createEmployee(
                admin, "muster-" + admin.slug() + "@example.com", "Mina", "Muster");
        LocalDate today = LocalDate.now();
        YearMonth month = YearMonth.of(today.getYear(), today.getMonthValue());
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        ResponseEntity<JsonNode> entry = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token());
        assertThat(entry.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> locked = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks",
                Map.of("year", today.getYear(), "month", today.getMonthValue()),
                admin.token());
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> grid = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/muster?from=" + from + "&to=" + to,
                null,
                admin.token());
        assertThat(grid.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = grid.getBody();
        assertThat(body.get("from").asString()).isEqualTo(from.toString());
        assertThat(body.get("to").asString()).isEqualTo(to.toString());
        assertThat(body.get("dates")).hasSize(to.getDayOfMonth());
        assertThat(body.get("periodLocked").asBoolean()).isTrue();
        JsonNode row = null;
        for (JsonNode candidate : body.get("content")) {
            if (employeeId.equals(candidate.get("employeeId").asString())) {
                row = candidate;
            }
        }
        assertThat(row).isNotNull();
        JsonNode todayCell = null;
        for (JsonNode cell : row.get("days")) {
            if (today.toString().equals(cell.get("date").asString())) {
                todayCell = cell;
            }
        }
        assertThat(todayCell).isNotNull();
        assertThat(todayCell.get("status").asString()).isEqualTo("ABSENT");
        assertThat(todayCell.get("marked").asBoolean()).isTrue();
        assertThat(todayCell.get("locked").asBoolean()).isTrue();
        assertThat(row.get("totals").get("absentDays").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(row.get("totals").get("totalDays").asInt()).isEqualTo(to.getDayOfMonth());

        ResponseEntity<JsonNode> tooWide = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/muster?from=" + from + "&to=" + to.plusDays(1),
                null,
                admin.token());
        assertThat(tooWide.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void managerSeesOnlyTeamAndExportHonoursScope() {
        Session admin = registerAndLogin("muster-manager");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "manager-" + admin.slug() + "@example.com",
                "MANAGER", "Team", "Manager");
        String managerEmployeeId = findEmployeeId(admin, manager.email());
        String reportId = createEmployeeReportingTo(
                admin, managerEmployeeId,
                "report-" + admin.slug() + "@example.com", "Direct", "Report");
        String unrelatedId = createEmployee(
                admin, "unrelated-" + admin.slug() + "@example.com", "Unrelated", "Employee");
        LocalDate today = LocalDate.now();
        YearMonth month = YearMonth.of(today.getYear(), today.getMonthValue());
        String range = "from=" + month.atDay(1) + "&to=" + month.atEndOfMonth();

        for (String employeeId : List.of(reportId, unrelatedId)) {
            assertThat(exchange(
                    HttpMethod.POST, "/api/v1/attendance",
                    Map.of("employeeId", employeeId, "attendanceDate", today.toString(),
                            "status", "ABSENT"),
                    admin.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        ResponseEntity<JsonNode> managerGrid = exchange(
                HttpMethod.GET, "/api/v1/attendance/muster?" + range, null, manager.token());
        assertThat(managerGrid.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode row : managerGrid.getBody().get("content")) {
            ids.add(row.get("employeeId").asString());
        }
        assertThat(ids).contains(reportId);
        assertThat(ids).doesNotContain(unrelatedId);
        assertThat(ids).doesNotContain(managerEmployeeId);

        ResponseEntity<byte[]> csv = restTemplate.exchange(
                "/api/v1/attendance/muster/export?" + range + "&format=csv",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(manager.token())),
                byte[].class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).contains("text/csv");
        String[] lines = new String(csv.getBody(), StandardCharsets.UTF_8).split("\n");
        assertThat(lines).hasSize(2);
        assertThat(lines[0]).contains("employeeCode").contains(today.toString());
        assertThat(lines[1]).contains("Direct Report").doesNotContain("Unrelated Employee");

        ResponseEntity<byte[]> xlsx = restTemplate.exchange(
                "/api/v1/attendance/muster/export?" + range + "&format=xlsx",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(manager.token())),
                byte[].class);
        assertThat(xlsx.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(xlsx.getHeaders().getContentType().toString())
                .contains("spreadsheetml");
        assertThat(xlsx.getBody()).isNotEmpty();
    }

    @Test
    void musterIsTenantScopedAndRequiresAttendancePermission() {
        Session first = registerAndLogin("muster-a");
        Session second = registerAndLogin("muster-b");
        String firstEmployee = createEmployee(
                first, "a-" + first.slug() + "@example.com", "Amy", "First");
        String secondEmployee = createEmployee(
                second, "b-" + second.slug() + "@example.com", "Ben", "Second");
        LocalDate today = LocalDate.now();
        YearMonth month = YearMonth.of(today.getYear(), today.getMonthValue());
        String range = "from=" + month.atDay(1) + "&to=" + month.atEndOfMonth();

        ResponseEntity<JsonNode> secondGrid = exchange(
                HttpMethod.GET, "/api/v1/attendance/muster?" + range, null, second.token());
        assertThat(secondGrid.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> secondIds = new java.util.ArrayList<>();
        for (JsonNode row : secondGrid.getBody().get("content")) {
            secondIds.add(row.get("employeeId").asString());
        }
        assertThat(secondIds).contains(secondEmployee);
        assertThat(secondIds).doesNotContain(firstEmployee);

        Session employee = createTenantUserWithRole(
                POSTGRES, first, "emp-" + first.slug() + "@example.com",
                "EMPLOYEE", "Plain", "Employee");
        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.GET, "/api/v1/attendance/muster?" + range, null, employee.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<byte[]> deniedExport = restTemplate.exchange(
                "/api/v1/attendance/muster/export?" + range,
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(employee.token())),
                byte[].class);
        assertThat(deniedExport.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
