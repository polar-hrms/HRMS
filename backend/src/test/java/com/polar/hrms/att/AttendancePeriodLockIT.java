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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendancePeriodLockIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void hrCorrectionAllowedWhileLocked() {
        Session admin = registerAndLogin("lock-hr-write");
        String employeeId = createEmployee(
                admin, "lock-hr-write-" + admin.slug() + "@example.com",
                "Locked", "Writer");
        LocalDate today = LocalDate.now();

        JsonNode created = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "PRESENT",
                        "checkInAt", today + "T09:00:00",
                        "checkOutAt", today + "T18:00:00"),
                admin.token()).getBody();

        ResponseEntity<JsonNode> lock = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks",
                Map.of("year", today.getYear(), "month", today.getMonthValue()),
                admin.token());
        assertThat(lock.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> corrected = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/" + created.get("attendanceId").asString(),
                Map.of(
                        "status", "HALF_DAY",
                        "checkInAt", today + "T09:00:00",
                        "checkOutAt", today + "T13:00:00",
                        "changeReason", "HR correction in a locked period"),
                admin.token());
        assertThat(corrected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(corrected.getBody().get("status").asString()).isEqualTo("HALF_DAY");
        assertThat(corrected.getBody().get("workedMinutes").asInt()).isEqualTo(240);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + created.get("attendanceId").asString() + "/history",
                null,
                admin.token());
        assertThat(history.getBody()).hasSize(2);
        JsonNode latest = history.getBody().get(1);
        assertThat(latest.get("changeType").asString()).isEqualTo("HR_CORRECTION");
        assertThat(latest.get("changeReason").asString())
                .isEqualTo("HR correction in a locked period");

        ResponseEntity<JsonNode> locks = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/period-locks?year=" + today.getYear(),
                null,
                admin.token());
        assertThat(locks.getBody()).hasSize(1);
        assertThat(locks.getBody().get(0).get("locked").asBoolean()).isTrue();
    }
}
