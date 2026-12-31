package com.polar.hrms.shift;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftOvernightIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void overnightShiftPreservesWallClockTimesAndResolvesNextDay() {
        Session session = registerAndLogin("overnight");
        JsonNode night = createShift(
                session, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5));
        String nightId = night.get("shiftId").asString();
        assertThat(night.get("isOvernight").asBoolean()).isTrue();
        assertThat(LocalTime.parse(night.get("startTime").asString()))
                .isEqualTo(LocalTime.of(22, 0));
        assertThat(LocalTime.parse(night.get("endTime").asString()))
                .isEqualTo(LocalTime.of(6, 0));

        JsonNode morning = createShift(
                session, "MORNING", "Morning Shift", "06:00:00", "14:00:00",
                List.of(1, 2, 3, 4, 5));
        assertThat(morning.get("isOvernight").asBoolean()).isFalse();

        String employeeId = createEmployee(session, session.email(), "Night", "Worker");
        ResponseEntity<JsonNode> assigned = assign(
                session,
                employeeId,
                nightId,
                LocalDate.now().minusDays(1),
                null,
                "Night rotation");
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null,
                session.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = current.getBody();
        assertThat(body.get("isOvernight").asBoolean()).isTrue();
        assertThat(body.get("endsAtNextDay").asBoolean()).isTrue();
        LocalDate asOf = LocalDate.parse(body.get("asOfDate").asString());
        assertThat(LocalDateTime.parse(body.get("endsAtLocal").asString()))
                .isEqualTo(LocalDateTime.of(asOf.plusDays(1), LocalTime.of(6, 0)));

        ResponseEntity<JsonNode> myShift = exchange(
                HttpMethod.GET, "/api/v1/shifts/me", null, session.token());
        assertThat(myShift.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode myCurrent = myShift.getBody().get("current");
        assertThat(myCurrent.get("isOvernight").asBoolean()).isTrue();
        assertThat(myCurrent.get("endsAtNextDay").asBoolean()).isTrue();
        assertThat(LocalDateTime.parse(myCurrent.get("endsAtLocal").asString()))
                .isEqualTo(LocalDateTime.of(asOf.plusDays(1), LocalTime.of(6, 0)));

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Boolean storedOvernight = owner.queryForObject(
                "SELECT is_overnight FROM polar_shift.shift_shifts WHERE shift_id = ?",
                Boolean.class,
                UUID.fromString(nightId));
        assertThat(storedOvernight).isTrue();

        Boolean generated = owner.queryForObject("""
                SELECT is_generated = 'ALWAYS'
                FROM information_schema.columns
                WHERE table_schema = 'polar_shift'
                  AND table_name = 'shift_shifts'
                  AND column_name = 'is_overnight'
                """, Boolean.class);
        assertThat(generated).isTrue();
    }

    @Test
    void equalStartAndEndTimesAreRejected() {
        Session session = registerAndLogin("overnight-invalid");

        ResponseEntity<JsonNode> equal = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("ZERO", "Zero Length", "09:00:00", "09:00:00", List.of(1)),
                session.token());
        assertThat(equal.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(equal.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> midnight = exchange(
                HttpMethod.POST,
                "/api/v1/shifts",
                shiftRequest("MID", "Midnight Zero", "00:00:00", "00:00:00", List.of(1)),
                session.token());
        assertThat(midnight.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(midnight.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }
}
