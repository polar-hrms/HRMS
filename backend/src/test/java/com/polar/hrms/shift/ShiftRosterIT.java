package com.polar.hrms.shift;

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
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M7-01: bulk shift assignment and roster resolution/scope.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftRosterIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void bulkAssignsIsAllOrNothingAndRosterResolvesShiftsWithTeamScope() {
        Session admin = registerAndLogin("roster");
        JsonNode day = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00", List.of(1, 2, 3, 4, 5));
        String shiftId = day.get("shiftId").asString();

        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "MANAGER", "Mona", "Manager");
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String reportEmail = "report-" + admin.slug() + "@example.com";
        Session report = createTenantUserWithRole(
                POSTGRES, admin, reportEmail, "EMPLOYEE", "Ravi", "Report",
                managerEmployeeId);
        String reportEmployeeId = findEmployeeId(admin, reportEmail);
        String otherId = createEmployee(
                admin, "other-" + admin.slug() + "@example.com", "Other", "Worker");

        LocalDate from = LocalDate.now().plusDays(1);
        LocalDate to = from.plusDays(2);
        Map<String, Object> bulk = new HashMap<>();
        bulk.put("shiftId", shiftId);
        bulk.put("effectiveFrom", from.toString());
        bulk.put("effectiveTo", to.toString());
        bulk.put("employeeIds", List.of(reportEmployeeId, otherId));
        ResponseEntity<JsonNode> assigned = exchange(HttpMethod.POST,
                "/api/v1/shifts/assignments/bulk", bulk, admin.token());
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assigned.getBody().get("requested").asInt()).isEqualTo(2);
        assertThat(assigned.getBody().get("applied").asInt()).isEqualTo(2);
        assertThat(assigned.getBody().get("errors").size()).isZero();

        // Conflicting bulk run applies nothing and reports a per-row error.
        Map<String, Object> conflict = new HashMap<>(bulk);
        conflict.put("shiftId", night.get("shiftId").asString());
        conflict.put("effectiveFrom", from.toString());
        conflict.put("effectiveTo", to.toString());
        ResponseEntity<JsonNode> rejected = exchange(HttpMethod.POST,
                "/api/v1/shifts/assignments/bulk", conflict, admin.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("requested").asInt()).isEqualTo(2);
        assertThat(rejected.getBody().get("applied").asInt()).isZero();
        assertThat(rejected.getBody().get("errors").size()).isEqualTo(2);
        assertThat(rejected.getBody().get("errors").get(0).get("errorCode").asString())
                .isEqualTo("SHIFT_OVERLAP");

        ResponseEntity<JsonNode> roster = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + to,
                null, admin.token());
        assertThat(roster.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(roster.getBody().get("days").asInt()).isEqualTo(3);
        JsonNode entries = roster.getBody().get("entries");
        assertThat(entries.valueStream()
                .filter(entry -> "DAY".equals(entry.get("shiftCode").asString())
                        && "ASSIGNMENT".equals(entry.get("source").asString()))
                .count()).isEqualTo(6);

        ResponseEntity<JsonNode> tooLong = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + from.plusDays(62),
                null, admin.token());
        assertThat(tooLong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLong.getBody().get("code").asString())
                .isEqualTo("ROSTER_RANGE_TOO_LONG");

        // Manager roster is limited to the reporting team.
        ResponseEntity<JsonNode> teamRoster = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + to,
                null, manager.token());
        assertThat(teamRoster.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode teamEntries = teamRoster.getBody().get("entries");
        assertThat(teamEntries.size()).isEqualTo(3);
        assertThat(teamEntries.valueStream().allMatch(entry ->
                reportEmployeeId.equals(entry.get("employeeId").asString()))).isTrue();

        // Employee without a roster permission is refused, and team roster
        // read does not grant bulk assignment.
        ResponseEntity<JsonNode> employeeRoster = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + to,
                null, report.token());
        assertThat(employeeRoster.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Map<String, Object> managerBulk = new HashMap<>(bulk);
        managerBulk.put("employeeIds", List.of(reportEmployeeId));
        ResponseEntity<JsonNode> managerWrite = exchange(HttpMethod.POST,
                "/api/v1/shifts/assignments/bulk", managerBulk, manager.token());
        assertThat(managerWrite.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> employeeWrite = exchange(HttpMethod.POST,
                "/api/v1/shifts/assignments/bulk", managerBulk, report.token());
        assertThat(employeeWrite.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // A manager with no reporting team gets an empty roster, not tenant data.
        String lonelyManagerEmail = "lonely-manager-" + admin.slug() + "@example.com";
        Session lonelyManager = createTenantUserWithRole(
                POSTGRES, admin, lonelyManagerEmail, "MANAGER", "Lina", "Manager");
        ResponseEntity<JsonNode> lonelyRoster = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + to,
                null, lonelyManager.token());
        assertThat(lonelyRoster.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lonelyRoster.getBody().get("entries").size()).isZero();

        // Another tenant sees none of tenant A's employees or shifts.
        Session other = registerAndLogin("roster-other");
        ResponseEntity<JsonNode> otherRoster = exchange(HttpMethod.GET,
                "/api/v1/shifts/roster?from=" + from + "&to=" + to,
                null, other.token());
        assertThat(otherRoster.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherRoster.getBody().get("entries").valueStream().noneMatch(entry ->
                reportEmployeeId.equals(entry.get("employeeId").asString())
                        || otherId.equals(entry.get("employeeId").asString()))).isTrue();
        Map<String, Object> crossBulk = new HashMap<>(bulk);
        crossBulk.put("employeeIds", List.of(reportEmployeeId));
        ResponseEntity<JsonNode> crossAssign = exchange(HttpMethod.POST,
                "/api/v1/shifts/assignments/bulk", crossBulk, other.token());
        assertThat(crossAssign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private String sessionEmail(Session session) {
        return session.email();
    }
}
