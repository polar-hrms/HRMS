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
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftCrudIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void createListUpdateDeactivateAndDeleteShift() {
        Session session = registerAndLogin("shift-crud");

        JsonNode created = createShift(
                session, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        String shiftId = created.get("shiftId").asString();
        assertThat(created.get("isOvernight").asBoolean()).isFalse();
        assertThat(LocalTime.parse(created.get("startTime").asString()))
                .isEqualTo(LocalTime.of(9, 0));
        assertThat(LocalTime.parse(created.get("endTime").asString()))
                .isEqualTo(LocalTime.of(18, 0));
        assertThat(created.get("workingDays").toString()).isEqualTo("[1,2,3,4,5]");
        assertThat(created.get("workingDaysSummary").asString())
                .isEqualTo("Mon, Tue, Wed, Thu, Fri");
        assertThat(created.get("weeklyOffSummary").asString()).isEqualTo("Sat, Sun");

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/shifts?q=general", null, session.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(list.getBody().get("content").get(0).get("shiftId").asString())
                .isEqualTo(shiftId);

        ResponseEntity<JsonNode> detail = exchange(
                HttpMethod.GET, "/api/v1/shifts/" + shiftId, null, session.token());
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detail.getBody().get("shiftName").asString()).isEqualTo("General Shift");
        assertThat(detail.getBody().get("workingDaysSummary").asString())
                .isEqualTo("Mon, Tue, Wed, Thu, Fri");
        assertThat(detail.getBody().get("weeklyOffSummary").asString())
                .isEqualTo("Sat, Sun");
        assertThat(detail.getBody().get("applicableWorkLocationId").isNull()).isTrue();
        assertThat(detail.getBody().get("applicableWorkLocationName").isNull()).isTrue();

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/shifts/" + shiftId,
                shiftRequest(
                        "GEN", "General Shift Updated", "08:30:00", "17:30:00",
                        List.of(1, 3, 5)),
                session.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("shiftName").asString())
                .isEqualTo("General Shift Updated");
        assertThat(updated.getBody().get("workingDays").toString()).isEqualTo("[1,3,5]");
        assertThat(updated.getBody().get("weeklyOffSummary").asString())
                .isEqualTo("Tue, Thu, Sat, Sun");

        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PATCH,
                "/api/v1/shifts/" + shiftId + "/status",
                Map.of("status", "INACTIVE"),
                session.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deactivated.getBody().get("active").asBoolean()).isFalse();

        ResponseEntity<JsonNode> activeOnly = exchange(
                HttpMethod.GET, "/api/v1/shifts?active=true", null, session.token());
        assertThat(activeOnly.getBody().get("totalElements").asInt()).isZero();
        ResponseEntity<JsonNode> inactiveOnly = exchange(
                HttpMethod.GET, "/api/v1/shifts?active=false", null, session.token());
        assertThat(inactiveOnly.getBody().get("totalElements").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE, "/api/v1/shifts/" + shiftId, null, session.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> afterDelete = exchange(
                HttpMethod.GET, "/api/v1/shifts/" + shiftId, null, session.token());
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsDuplicateCodeInvalidWorkingDaysAndEqualTimes() {
        Session session = registerAndLogin("shift-invalid");
        createShift(session, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3));

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("gen", "Duplicate", "09:00:00", "18:00:00", List.of(1)),
                session.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString()).isEqualTo("CODE_ALREADY_EXISTS");

        ResponseEntity<JsonNode> noDays = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("NODAYS", "No Days", "09:00:00", "18:00:00", List.of()),
                session.token());
        assertThat(noDays.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noDays.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> duplicateDays = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("DUPS", "Duplicate Days", "09:00:00", "18:00:00", List.of(1, 1)),
                session.token());
        assertThat(duplicateDays.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(duplicateDays.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> equalTimes = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("ZERO", "Zero Length", "09:00:00", "09:00:00", List.of(1)),
                session.token());
        assertThat(equalTimes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(equalTimes.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void shiftApplicableWorkLocationIsValidatedResolvedAndFiltered() {
        Session session = registerAndLogin("shift-location");
        String branchId = createBranch(session, "HYD", "Hyderabad Branch");
        String hqId = createWorkLocation(session, branchId, "HYD-HQ", "Hyderabad HQ");
        String plantId = createWorkLocation(session, branchId, "HYD-PLANT", "Hyderabad Plant");

        Map<String, Object> createRequest =
                shiftRequest("HQ", "HQ Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        createRequest.put("applicableWorkLocationId", hqId);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/shifts", createRequest, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String shiftId = created.getBody().get("shiftId").asString();
        assertThat(created.getBody().get("applicableWorkLocationId").asString())
                .isEqualTo(hqId);
        assertThat(created.getBody().get("applicableWorkLocationName").asString())
                .isEqualTo("Hyderabad HQ");

        ResponseEntity<JsonNode> hqList = exchange(
                HttpMethod.GET,
                "/api/v1/shifts?applicableWorkLocationId=" + hqId,
                null,
                session.token());
        assertThat(hqList.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(hqList.getBody().get("content").get(0).get("shiftId").asString())
                .isEqualTo(shiftId);

        ResponseEntity<JsonNode> plantList = exchange(
                HttpMethod.GET,
                "/api/v1/shifts?applicableWorkLocationId=" + plantId,
                null,
                session.token());
        assertThat(plantList.getBody().get("totalElements").asInt()).isZero();

        Map<String, Object> updateRequest =
                shiftRequest("HQ", "HQ Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        updateRequest.put("applicableWorkLocationId", plantId);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/shifts/" + shiftId,
                updateRequest,
                session.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("applicableWorkLocationId").asString())
                .isEqualTo(plantId);
        assertThat(updated.getBody().get("applicableWorkLocationName").asString())
                .isEqualTo("Hyderabad Plant");

        Map<String, Object> unknownRequest =
                shiftRequest("UNKNOWN", "Unknown Location", "09:00:00", "18:00:00", List.of(1));
        unknownRequest.put("applicableWorkLocationId", UUID.randomUUID().toString());
        ResponseEntity<JsonNode> unknownLocation = exchange(
                HttpMethod.POST, "/api/v1/shifts", unknownRequest, session.token());
        assertThat(unknownLocation.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknownLocation.getBody().get("code").asString())
                .isEqualTo("WORK_LOCATION_NOT_FOUND");

        deactivateWorkLocation(session, plantId);

        Map<String, Object> inactiveRequest =
                shiftRequest("INACTIVE", "Inactive Location", "09:00:00", "18:00:00", List.of(1));
        inactiveRequest.put("applicableWorkLocationId", plantId);
        ResponseEntity<JsonNode> inactiveLocation = exchange(
                HttpMethod.POST, "/api/v1/shifts", inactiveRequest, session.token());
        assertThat(inactiveLocation.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(inactiveLocation.getBody().get("code").asString())
                .isEqualTo("WORK_LOCATION_INACTIVE");

        ResponseEntity<JsonNode> inactiveUpdate = exchange(
                HttpMethod.PUT,
                "/api/v1/shifts/" + shiftId,
                updateRequest,
                session.token());
        assertThat(inactiveUpdate.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(inactiveUpdate.getBody().get("code").asString())
                .isEqualTo("WORK_LOCATION_INACTIVE");
    }

    @Test
    void overnightShiftAppearsInListWithNextDayIndicator() {
        Session session = registerAndLogin("shift-overnight-list");
        JsonNode created = createShift(
                session,
                "NIGHT",
                "Night Shift",
                "22:00:00",
                "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));
        assertThat(created.get("isOvernight").asBoolean()).isTrue();

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/shifts?q=night", null, session.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().get("totalElements").asInt()).isEqualTo(1);
        JsonNode row = list.getBody().get("content").get(0);
        assertThat(row.get("shiftCode").asString()).isEqualTo("NIGHT");
        assertThat(row.get("isOvernight").asBoolean()).isTrue();
        assertThat(LocalTime.parse(row.get("startTime").asString()))
                .isEqualTo(LocalTime.of(22, 0));
        assertThat(LocalTime.parse(row.get("endTime").asString()))
                .isEqualTo(LocalTime.of(6, 0));
        assertThat(row.get("workingDaysSummary").asString())
                .isEqualTo("Mon, Tue, Wed, Thu, Fri, Sat, Sun");
        assertThat(row.get("weeklyOffSummary").asString()).isEmpty();
    }

    @Test
    void shiftEditsPreserveAssignmentHistoryAndBlockDelete() {
        Session session = registerAndLogin("shift-history");
        String employeeId = createEmployee(session, session.email(), "History", "Employee");
        JsonNode shift = createShift(
                session, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        String shiftId = shift.get("shiftId").asString();
        LocalDate effectiveFrom = LocalDate.now().minusDays(5);

        ResponseEntity<JsonNode> assigned = assign(
                session, employeeId, shiftId, effectiveFrom, null, "Initial assignment");
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String assignmentId = assigned.getBody().get("shiftAssignmentId").asString();
        assertThat(assigned.getBody().get("shiftName").asString()).isEqualTo("General Shift");

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/shifts/" + shiftId,
                shiftRequest(
                        "GEN", "Renamed Shift", "10:00:00", "19:00:00", List.of(2, 3, 4)),
                session.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null,
                session.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(1);
        JsonNode row = history.getBody().get(0);
        assertThat(row.get("shiftAssignmentId").asString()).isEqualTo(assignmentId);
        assertThat(row.get("effectiveFrom").asString()).isEqualTo(effectiveFrom.toString());
        assertThat(row.get("effectiveTo").isNull()).isTrue();
        assertThat(row.get("shiftName").asString()).isEqualTo("Renamed Shift");
        assertThat(LocalTime.parse(row.get("startTime").asString()))
                .isEqualTo(LocalTime.of(10, 0));

        ResponseEntity<JsonNode> deleteBlocked = exchange(
                HttpMethod.DELETE, "/api/v1/shifts/" + shiftId, null, session.token());
        assertThat(deleteBlocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(deleteBlocked.getBody().get("code").asString()).isEqualTo("SHIFT_IN_USE");

        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PATCH,
                "/api/v1/shifts/" + shiftId + "/status",
                Map.of("status", "INACTIVE"),
                session.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null,
                session.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody().get("shiftId").asString()).isEqualTo(shiftId);
    }
}
