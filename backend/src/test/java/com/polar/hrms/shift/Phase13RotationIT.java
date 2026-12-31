package com.polar.hrms.shift;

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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class Phase13RotationIT extends AttendanceITSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17")
                    .withDatabaseName("phase13_rotation")
                    .withUsername("postgres")
                    .withPassword("postgres");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void rotationResolvesTheShiftForEachDateUsingThePatternOffset() {
        Session admin = registerAndLogin("rot");
        String email = "rot-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Rita", "Rotation");
        JsonNode early = createShift(
                admin, "ROT-A", "Rotation A", "06:00", "14:00",
                List.of(1, 2, 3, 4, 5));
        JsonNode late = createShift(
                admin, "ROT-B", "Rotation B", "14:00", "22:00",
                List.of(1, 2, 3, 4, 5));

        Map<String, Object> sequence = new HashMap<>();
        sequence.put("patternCode", "TWO-AND-TWO");
        sequence.put("patternName", "Two days early, two days late");
        sequence.put("cycleDays", 4);
        sequence.put("shiftSequence", List.of(
                Map.of("shiftId", early.get("shiftId").asString(), "daysCount", 2),
                Map.of("shiftId", late.get("shiftId").asString(), "daysCount", 2)));
        sequence.put("active", true);
        ResponseEntity<JsonNode> pattern = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-patterns",
                sequence, admin.token());
        assertThat(pattern.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String patternId = pattern.getBody().get("rotationPatternId").asString();

        LocalDate start = nextMonday();
        Map<String, Object> assignment = new HashMap<>();
        assignment.put("employeeId", employeeId);
        assignment.put("rotationPatternId", patternId);
        assignment.put("patternOffset", 0);
        assignment.put("effectiveFrom", start.toString());
        ResponseEntity<JsonNode> assigned = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-assignments",
                assignment, admin.token());
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(resolve(admin, employeeId, start).get("shiftCode").asString())
                .isEqualTo("ROT-A");
        assertThat(resolve(admin, employeeId, start.plusDays(1)).get("shiftCode").asString())
                .isEqualTo("ROT-A");
        assertThat(resolve(admin, employeeId, start.plusDays(2)).get("shiftCode").asString())
                .isEqualTo("ROT-B");
        assertThat(resolve(admin, employeeId, start.plusDays(4)).get("shiftCode").asString())
                .isEqualTo("ROT-A");
        assertThat(resolve(admin, employeeId, start.plusDays(4)).get("cycleDay").asInt())
                .isEqualTo(1);
    }

    private JsonNode resolve(Session session, String employeeId, LocalDate date) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/shifts/rotation-assignments/resolve?employeeId="
                        + employeeId + "&date=" + date,
                null,
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private LocalDate nextMonday() {
        LocalDate date = LocalDate.now().plusDays(1);
        while (date.getDayOfWeek() != DayOfWeek.MONDAY) {
            date = date.plusDays(1);
        }
        return date;
    }
}
