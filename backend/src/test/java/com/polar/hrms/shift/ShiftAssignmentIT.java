package com.polar.hrms.shift;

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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftAssignmentIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void assignCurrentHistoryAndEndLifecycle() {
        Session session = registerAndLogin("shift-assign");
        String employeeId = createEmployee(session, session.email(), "Assign", "Employee");
        JsonNode dayShift = createShift(
                session, "DAY", "Day Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        JsonNode eveningShift = createShift(
                session, "EVE", "Evening Shift", "14:00:00", "22:00:00", List.of(1, 2, 3, 4, 5));
        JsonNode nightShift = createShift(
                session, "NIGHT", "Night Shift", "22:00:00", "06:00:00", List.of(1, 2, 3, 4, 5));
        String dayShiftId = dayShift.get("shiftId").asString();
        String eveningShiftId = eveningShift.get("shiftId").asString();
        String nightShiftId = nightShift.get("shiftId").asString();
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> first = assign(
                session,
                employeeId,
                dayShiftId,
                today.minusDays(10),
                today.minusDays(1),
                "Initial assignment");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String firstId = first.getBody().get("shiftAssignmentId").asString();

        ResponseEntity<JsonNode> second = assign(
                session, employeeId, eveningShiftId, today, null, "Shift change");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondId = second.getBody().get("shiftAssignmentId").asString();

        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null,
                session.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody().get("shiftId").asString()).isEqualTo(eveningShiftId);
        assertThat(current.getBody().get("asOfDate").asString()).isEqualTo(today.toString());

        ResponseEntity<JsonNode> historical = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current?asOf="
                        + today.minusDays(5),
                null,
                session.token());
        assertThat(historical.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historical.getBody().get("shiftId").asString()).isEqualTo(dayShiftId);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null,
                session.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(2);
        assertThat(history.getBody().get(0).get("shiftAssignmentId").asString())
                .isEqualTo(secondId);
        assertThat(history.getBody().get(1).get("shiftAssignmentId").asString())
                .isEqualTo(firstId);

        ResponseEntity<JsonNode> overlap = assign(
                session,
                employeeId,
                dayShiftId,
                today.minusDays(2),
                today.plusDays(2),
                "Overlapping assignment");
        assertThat(overlap.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(overlap.getBody().get("code").asString())
                .isEqualTo("SHIFT_ASSIGNMENT_OVERLAP");

        ResponseEntity<JsonNode> invalidRange = assign(
                session,
                employeeId,
                dayShiftId,
                today.plusDays(5),
                today.plusDays(1),
                null);
        assertThat(invalidRange.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidRange.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> invalidEnd = endAssignment(
                session, employeeId, secondId, today.minusDays(1));
        assertThat(invalidEnd.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidEnd.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> ended = endAssignment(
                session, employeeId, secondId, today.plusDays(9));
        assertThat(ended.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ended.getBody().get("effectiveTo").asString())
                .isEqualTo(today.plusDays(9).toString());

        ResponseEntity<JsonNode> adjacent = assign(
                session, employeeId, nightShiftId, today.plusDays(10), null, "Adjacent");
        assertThat(adjacent.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> future = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current?asOf="
                        + today.plusDays(10),
                null,
                session.token());
        assertThat(future.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(future.getBody().get("shiftId").asString()).isEqualTo(nightShiftId);
    }

    @Test
    void workLocationMismatchIsRejected() {
        Session session = registerAndLogin("shift-location-assign");
        String branchId = createBranch(session, "HYD", "Hyderabad Branch");
        String hqId = createWorkLocation(session, branchId, "HYD-HQ", "Hyderabad HQ");
        String plantId = createWorkLocation(session, branchId, "HYD-PLANT", "Hyderabad Plant");
        String employeeAtHq = createEmployee(
                session, "hq-" + session.slug() + "@example.com", "HQ", "Employee", hqId);
        String employeeWithoutLocation = createEmployee(
                session,
                "none-" + session.slug() + "@example.com",
                "No",
                "Location");
        JsonNode hqShift = createShift(
                session, "HQ", "HQ Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5), hqId);
        JsonNode plantShift = createShift(
                session, "PLANT", "Plant Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5), plantId);
        String hqShiftId = hqShift.get("shiftId").asString();
        String plantShiftId = plantShift.get("shiftId").asString();
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> matching = assign(
                session, employeeAtHq, hqShiftId, today, null, "Matching location");
        assertThat(matching.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(matching.getBody().get("shiftId").asString()).isEqualTo(hqShiftId);

        ResponseEntity<JsonNode> differentLocation = assign(
                session, employeeAtHq, plantShiftId, today, null, "Wrong location");
        assertThat(differentLocation.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(differentLocation.getBody().get("code").asString())
                .isEqualTo("WORK_LOCATION_MISMATCH");

        ResponseEntity<JsonNode> missingLocation = assign(
                session, employeeWithoutLocation, hqShiftId, today, null, "No location");
        assertThat(missingLocation.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missingLocation.getBody().get("code").asString())
                .isEqualTo("WORK_LOCATION_MISMATCH");
    }

    @Test
    void reassigningWithLaterStartAutoClosesPreviousOpenAssignment() {
        Session session = registerAndLogin("shift-reassign");
        String employeeId = createEmployee(
                session, session.email(), "Reassign", "Employee");
        JsonNode dayShift = createShift(
                session, "DAY", "Day Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5));
        JsonNode nightShift = createShift(
                session, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5));
        String dayShiftId = dayShift.get("shiftId").asString();
        String nightShiftId = nightShift.get("shiftId").asString();
        LocalDate today = LocalDate.now();
        LocalDate firstStart = today.minusDays(10);

        ResponseEntity<JsonNode> first = assign(
                session, employeeId, dayShiftId, firstStart, null, "Initial assignment");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String firstId = first.getBody().get("shiftAssignmentId").asString();

        ResponseEntity<JsonNode> replacement = assign(
                session, employeeId, nightShiftId, today, null, "Shift rotation");
        assertThat(replacement.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String replacementId = replacement.getBody().get("shiftAssignmentId").asString();

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null,
                session.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(2);
        JsonNode currentRow = history.getBody().get(0);
        JsonNode previousRow = history.getBody().get(1);
        assertThat(currentRow.get("shiftAssignmentId").asString()).isEqualTo(replacementId);
        assertThat(currentRow.get("shiftId").asString()).isEqualTo(nightShiftId);
        assertThat(currentRow.get("effectiveFrom").asString()).isEqualTo(today.toString());
        assertThat(currentRow.get("effectiveTo").isNull()).isTrue();
        assertThat(previousRow.get("shiftAssignmentId").asString()).isEqualTo(firstId);
        assertThat(previousRow.get("shiftId").asString()).isEqualTo(dayShiftId);
        assertThat(previousRow.get("effectiveFrom").asString()).isEqualTo(firstStart.toString());
        assertThat(previousRow.get("effectiveTo").asString())
                .isEqualTo(today.minusDays(1).toString());

        ResponseEntity<JsonNode> sameStart = assign(
                session, employeeId, dayShiftId, today, null, "Same start date");
        assertThat(sameStart.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(sameStart.getBody().get("code").asString())
                .isEqualTo("SHIFT_ASSIGNMENT_OVERLAP");

        ResponseEntity<JsonNode> historyAfterConflict = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null,
                session.token());
        assertThat(historyAfterConflict.getBody()).hasSize(2);
        assertThat(historyAfterConflict.getBody().get(0).get("shiftAssignmentId").asString())
                .isEqualTo(replacementId);
        assertThat(historyAfterConflict.getBody().get(0).get("effectiveTo").isNull()).isTrue();
    }

    @Test
    void inactiveShiftAndUnknownReferencesAreRejected() {
        Session session = registerAndLogin("shift-reject");
        String employeeId = createEmployee(session, session.email(), "Reject", "Employee");
        JsonNode shift = createShift(
                session, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3));
        String shiftId = shift.get("shiftId").asString();
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> unknownEmployee = assign(
                session, UUID.randomUUID().toString(), shiftId, today, null, null);
        assertThat(unknownEmployee.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknownEmployee.getBody().get("code").asString()).isEqualTo("NOT_FOUND");

        ResponseEntity<JsonNode> unknownShift = assign(
                session, employeeId, UUID.randomUUID().toString(), today, null, null);
        assertThat(unknownShift.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknownShift.getBody().get("code").asString()).isEqualTo("NOT_FOUND");

        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PATCH,
                "/api/v1/shifts/" + shiftId + "/status",
                Map.of("status", "INACTIVE"),
                session.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> inactive = assign(
                session, employeeId, shiftId, today, null, null);
        assertThat(inactive.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(inactive.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }
}
