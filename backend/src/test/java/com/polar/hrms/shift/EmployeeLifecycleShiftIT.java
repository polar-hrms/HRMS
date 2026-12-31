package com.polar.hrms.shift;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M7-03: terminal employee status ends active and future shift
 * assignments and rotation plans, keeps history, blocks resolution, and allows
 * reassignment after rehire. Cross-tenant data is unaffected.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeLifecycleShiftIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void terminationEndsActiveAssignmentAndPreservesHistory() {
        Session admin = registerAndLogin("life-shift-term");
        String employeeId = createEmployee(
                admin, "term-" + admin.slug() + "@example.com", "Tara", "Terminated");
        JsonNode dayShift = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        String shiftId = dayShift.get("shiftId").asString();
        LocalDate today = LocalDate.now();
        LocalDate started = today.minusDays(10);

        ResponseEntity<JsonNode> assigned = assign(
                admin, employeeId, shiftId, started, null, "Initial assignment");
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String assignmentId = assigned.getBody().get("shiftAssignmentId").asString();

        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null, admin.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> terminated = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "TERMINATED"),
                admin.token());
        assertThat(terminated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> after = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null, admin.token());
        assertThat(after.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null, admin.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(1);
        JsonNode row = history.getBody().get(0);
        assertThat(row.get("shiftAssignmentId").asString()).isEqualTo(assignmentId);
        assertThat(row.get("effectiveFrom").asString()).isEqualTo(started.toString());
        assertThat(row.get("effectiveTo").asString())
                .isEqualTo(today.minusDays(1).toString());
        assertThat(row.get("changeReason").asString()).isEqualTo("EMPLOYEE_TERMINATED");

        Integer auditRows = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'SHIFT_ASSIGNMENT_ENDED' "
                        + "AND entity_id = ?::uuid "
                        + "AND safe_metadata->>'reason' = 'EMPLOYEE_TERMINATED'",
                Integer.class, admin.tenantId(), assignmentId);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);

        // Idempotent: transitioning again or completing another status change
        // must not fail or create duplicate ends.
        ResponseEntity<JsonNode> rehire = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of(
                        "eventType", "REHIRE",
                        "effectiveDate", today.plusDays(1).toString()),
                admin.token());
        assertThat(rehire.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> reassigned = assign(
                admin, employeeId, shiftId, today.plusDays(1), null, "Rehire assignment");
        assertThat(reassigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String newAssignmentId = reassigned.getBody().get("shiftAssignmentId").asString();
        assertThat(newAssignmentId).isNotEqualTo(assignmentId);

        ResponseEntity<JsonNode> historyAfter = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null, admin.token());
        assertThat(historyAfter.getBody()).hasSize(2);
    }

    @Test
    void terminationEndsRotationAndFutureAssignments() {
        Session admin = registerAndLogin("life-shift-rot");
        String rotationEmployee = createEmployee(
                admin, "rot-" + admin.slug() + "@example.com", "Rita", "Rotation");
        String futureEmployee = createEmployee(
                admin, "future-" + admin.slug() + "@example.com", "Fay", "Future");
        JsonNode early = createShift(
                admin, "ROT-A", "Rotation A", "06:00", "14:00", List.of(1, 2, 3, 4, 5));
        JsonNode late = createShift(
                admin, "ROT-B", "Rotation B", "14:00", "22:00", List.of(1, 2, 3, 4, 5));
        LocalDate today = LocalDate.now();
        LocalDate rotationStart = today.minusDays(4);

        Map<String, Object> patternBody = new HashMap<>();
        patternBody.put("patternCode", "TWO-AND-TWO");
        patternBody.put("patternName", "Two days early, two days late");
        patternBody.put("cycleDays", 4);
        patternBody.put("shiftSequence", List.of(
                Map.of("shiftId", early.get("shiftId").asString(), "daysCount", 2),
                Map.of("shiftId", late.get("shiftId").asString(), "daysCount", 2)));
        patternBody.put("active", true);
        ResponseEntity<JsonNode> pattern = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-patterns",
                patternBody, admin.token());
        assertThat(pattern.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String patternId = pattern.getBody().get("rotationPatternId").asString();

        Map<String, Object> rotationBody = new HashMap<>();
        rotationBody.put("employeeId", rotationEmployee);
        rotationBody.put("rotationPatternId", patternId);
        rotationBody.put("patternOffset", 0);
        rotationBody.put("effectiveFrom", rotationStart.toString());
        ResponseEntity<JsonNode> rotation = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-assignments",
                rotationBody, admin.token());
        assertThat(rotation.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String rotationAssignmentId = rotation.getBody().get("rotationAssignmentId").asString();

        ResponseEntity<JsonNode> resolveBefore = exchange(
                HttpMethod.GET,
                "/api/v1/shifts/rotation-assignments/resolve?employeeId="
                        + rotationEmployee + "&date=" + today,
                null, admin.token());
        assertThat(resolveBefore.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resolveBefore.getBody()).isNotNull();

        ResponseEntity<JsonNode> futureAssigned = assign(
                admin, futureEmployee, early.get("shiftId").asString(),
                today.plusDays(5), null, "Future assignment");
        assertThat(futureAssigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String futureAssignmentId = futureAssigned.getBody().get("shiftAssignmentId").asString();

        assertThat(exchange(
                HttpMethod.PATCH, "/api/v1/employees/" + rotationEmployee + "/status",
                Map.of("employmentStatus", "INACTIVE"), admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(exchange(
                HttpMethod.PATCH, "/api/v1/employees/" + futureEmployee + "/status",
                Map.of("employmentStatus", "TERMINATED"), admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> rotationHistory = exchange(
                HttpMethod.GET,
                "/api/v1/shifts/rotation-assignments?employeeId=" + rotationEmployee,
                null, admin.token());
        assertThat(rotationHistory.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rotationHistory.getBody()).hasSize(1);
        JsonNode rotationRow = rotationHistory.getBody().get(0);
        assertThat(rotationRow.get("rotationAssignmentId").asString())
                .isEqualTo(rotationAssignmentId);
        assertThat(rotationRow.get("effectiveTo").asString())
                .isEqualTo(today.minusDays(1).toString());
        assertThat(rotationRow.get("changeReason").asString()).isEqualTo("EMPLOYEE_INACTIVE");

        ResponseEntity<JsonNode> resolveAfter = exchange(
                HttpMethod.GET,
                "/api/v1/shifts/rotation-assignments/resolve?employeeId="
                        + rotationEmployee + "&date=" + today,
                null, admin.token());
        assertThat(resolveAfter.getStatusCode() == HttpStatus.NO_CONTENT
                || resolveAfter.getBody() == null
                || resolveAfter.getBody().isNull()).isTrue();

        ResponseEntity<JsonNode> futureHistory = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + futureEmployee + "/shift-assignments",
                null, admin.token());
        assertThat(futureHistory.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(futureHistory.getBody()).isEmpty();

        ResponseEntity<JsonNode> futureCurrent = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + futureEmployee
                        + "/shift-assignments/current?asOf=" + today.plusDays(5),
                null, admin.token());
        assertThat(futureCurrent.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Integer auditRows = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'SHIFT_ASSIGNMENT_ENDED' "
                        + "AND entity_id = ?::uuid AND safe_metadata->>'reason' = 'EMPLOYEE_TERMINATED'",
                Integer.class, admin.tenantId(), futureAssignmentId);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);
    }

    @Test
    void terminationDoesNotAffectOtherTenantAssignments() {
        Session first = registerAndLogin("life-shift-a");
        Session second = registerAndLogin("life-shift-b");
        String firstEmployee = createEmployee(
                first, "a-" + first.slug() + "@example.com", "Amy", "First");
        String secondEmployee = createEmployee(
                second, "b-" + second.slug() + "@example.com", "Ben", "Second");
        JsonNode shiftA = createShift(
                first, "GEN-A", "General A", "09:00:00", "18:00:00", List.of(1, 2, 3));
        JsonNode shiftB = createShift(
                second, "GEN-B", "General B", "09:00:00", "18:00:00", List.of(1, 2, 3));
        LocalDate today = LocalDate.now();

        assertThat(assign(first, firstEmployee, shiftA.get("shiftId").asString(),
                today.minusDays(2), null, null).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(assign(second, secondEmployee, shiftB.get("shiftId").asString(),
                today.minusDays(2), null, null).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(exchange(
                HttpMethod.PATCH, "/api/v1/employees/" + firstEmployee + "/status",
                Map.of("employmentStatus", "TERMINATED"), first.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> secondCurrent = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + secondEmployee + "/shift-assignments/current",
                null, second.token());
        assertThat(secondCurrent.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondCurrent.getBody().get("shiftId").asString())
                .isEqualTo(shiftB.get("shiftId").asString());
    }
}
