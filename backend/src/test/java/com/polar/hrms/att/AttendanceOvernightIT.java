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
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-33 derivation edge cases around shift changes and weekly offs. Each test
 * moves the tenant into a timezone where the intended local wall-clock window
 * is active, so the assertion is deterministic regardless of when the suite
 * runs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceOvernightIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void attendanceDateForShiftChange() {
        Session admin = registerAndLogin("overnight-change");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "overnight-change-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Night", "Change");
        String employeeId = findEmployeeId(admin, employee.email());

        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));
        JsonNode day = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));

        ZoneId tailZone = zoneWithLocalTimeBefore(LocalTime.of(6, 0));
        switchTimezone(admin, tailZone);
        LocalDate tenantToday = LocalDate.now(tailZone);
        LocalDate yesterday = tenantToday.minusDays(1);
        assign(admin, employeeId, night.get("shiftId").asString(), yesterday, yesterday);
        assign(admin, employeeId, day.get("shiftId").asString(), tenantToday, null);

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(checkIn.getBody().get("attendanceDate").asString())
                .isEqualTo(yesterday.toString());
        assertThat(checkIn.getBody().get("shiftCode").asString()).isEqualTo("NIGHT");
    }

    @Test
    void attendanceDateAfterWeeklyOff() {
        Session admin = registerAndLogin("overnight-weekly-off");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "overnight-weekly-off-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Night", "WeeklyOff");
        String employeeId = findEmployeeId(admin, employee.email());

        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));

        ZoneId nightZone = zoneWithLocalTimeAtOrAfter(LocalTime.of(22, 30));
        switchTimezone(admin, nightZone);
        LocalDate tenantToday = LocalDate.now(nightZone);
        // Yesterday is a weekly off: no assignment covers the previous day.
        assign(admin, employeeId, night.get("shiftId").asString(), tenantToday, null);

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(checkIn.getBody().get("attendanceDate").asString())
                .isEqualTo(tenantToday.toString());
        assertThat(checkIn.getBody().get("shiftCode").asString()).isEqualTo("NIGHT");
    }

    private void switchTimezone(Session admin, ZoneId zone) {
        JsonNode profile = exchange(
                HttpMethod.GET, "/api/v1/org/profile", null, admin.token()).getBody();
        Map<String, Object> update = new HashMap<>();
        profile.propertyNames().forEach(field -> {
            if (!profile.get(field).isNull()) {
                update.put(field, profile.get(field).asString());
            }
        });
        update.put("timezone", zone.getId());
        assertThat(exchange(
                HttpMethod.PUT, "/api/v1/org/profile", update, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ZoneId zoneWithLocalTimeBefore(LocalTime cutoff) {
        return ZoneId.getAvailableZoneIds().stream()
                .map(ZoneId::of)
                .filter(zone -> LocalTime.now(zone).isBefore(cutoff))
                .findFirst()
                .orElseThrow();
    }

    private ZoneId zoneWithLocalTimeAtOrAfter(LocalTime start) {
        return ZoneId.getAvailableZoneIds().stream()
                .map(ZoneId::of)
                .filter(zone -> !LocalTime.now(zone).isBefore(start))
                .findFirst()
                .orElseThrow();
    }
}
