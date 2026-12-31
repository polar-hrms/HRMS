package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceSelfServiceIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Test
    void checkInCreatesPresentRecordAndHistory() {
        Session admin = registerAndLogin("self-checkin");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-checkin-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Self", "Checkin");

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/check-in",
                Map.of("workFromHome", false, "remarks", "On time"),
                employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode record = checkIn.getBody();
        assertThat(record.get("status").asString()).isEqualTo("PRESENT");
        assertThat(record.get("checkInAt").isNull()).isFalse();
        assertThat(record.get("checkOutAt").isNull()).isTrue();
        assertThat(record.get("checkInSource").asString()).isEqualTo("SELF_WEB");
        assertThat(record.get("employeeName").asString()).isEqualTo("Self Checkin");

        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/attendance/me", null, employee.token());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("records")).hasSize(1);
        assertThat(me.getBody().get("summary").get("presentDays").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + record.get("attendanceId").asString() + "/history",
                null,
                employee.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(1);
        assertThat(history.getBody().get(0).get("changeType").asString())
                .isEqualTo("CHECK_IN");
    }

    @Test
    void duplicateCheckInIsRejected() {
        Session admin = registerAndLogin("self-dup");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-dup-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Dup", "Checkin");

        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance/check-in",
                Map.of(), employee.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_ALREADY_CHECKED_IN");
    }

    @Test
    void checkOutClosesTheOpenRecord() {
        Session admin = registerAndLogin("self-checkout");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-checkout-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Check", "Out");

        JsonNode checkedIn = exchange(HttpMethod.POST, "/api/v1/attendance/check-in",
                Map.of(), employee.token()).getBody();
        ResponseEntity<JsonNode> checkedOut = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/check-out",
                Map.of("remarks", "Done"),
                employee.token());
        assertThat(checkedOut.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(checkedOut.getBody().get("checkOutAt").isNull()).isFalse();
        assertThat(checkedOut.getBody().get("workedMinutes").asInt()).isGreaterThanOrEqualTo(0);
        assertThat(checkedOut.getBody().get("status").asString()).isIn("PRESENT", "HALF_DAY");

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + checkedIn.get("attendanceId").asString() + "/history",
                null,
                employee.token());
        assertThat(history.getBody()).hasSize(2);

        ResponseEntity<JsonNode> again = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-out", Map.of(), employee.token());
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_NO_OPEN_CHECK_IN");
    }

    @Test
    void checkOutWithoutCheckInIsRejected() {
        Session admin = registerAndLogin("self-no-open");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-no-open-" + admin.slug() + "@example.com",
                "EMPLOYEE", "No", "Open");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-out", Map.of(), employee.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_NO_OPEN_CHECK_IN");
    }

    @Test
    void platformAdministratorIsRejectedFromAttendanceApis() {
        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "email", "platform.admin@polar.local",
                                "password", platformAdminPassword),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().tenantId()).isNull();

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/attendance", null,
                login.getBody().accessToken());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(),
                login.getBody().accessToken());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void employeeCannotReadAnotherEmployeesAttendance() {
        Session admin = registerAndLogin("self-other");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-other-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Other", "Reader");
        String otherEmployeeId = createEmployee(
                admin, "other-" + admin.slug() + "@example.com", "Other", "Person");

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", otherEmployeeId,
                        "attendanceDate", LocalDate.now().toString(),
                        "status", "ABSENT",
                        "remarks", "No show"),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + created.getBody().get("attendanceId").asString(),
                null,
                employee.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> deniedList = exchange(
                HttpMethod.GET, "/api/v1/attendance", null, employee.token());
        assertThat(deniedList.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void overnightShiftCheckInUsesTheShiftStartDate() {
        Session admin = registerAndLogin("self-overnight");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-overnight-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Night", "Shift");
        String employeeId = findEmployeeId(admin, employee.email());
        JsonNode shift = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));

        // Move the tenant into a timezone where it is currently before 06:00 so
        // the overnight tail is deterministic regardless of when the test runs.
        java.time.ZoneId nightZone = java.time.ZoneId.getAvailableZoneIds().stream()
                .map(java.time.ZoneId::of)
                .filter(zone -> java.time.LocalTime.now(zone)
                        .isBefore(java.time.LocalTime.of(6, 0)))
                .findFirst()
                .orElseThrow();
        JsonNode profile = exchange(
                HttpMethod.GET, "/api/v1/org/profile", null, admin.token()).getBody();
        Map<String, Object> update = new java.util.HashMap<>();
        profile.propertyNames().forEach(field -> {
            if (!profile.get(field).isNull()) {
                update.put(field, profile.get(field).asString());
            }
        });
        update.put("timezone", nightZone.getId());
        assertThat(exchange(
                HttpMethod.PUT, "/api/v1/org/profile", update, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        LocalDate tenantToday = LocalDate.now(nightZone);
        LocalDate attendanceDate = tenantToday.minusDays(1);
        assign(admin, employeeId, shift.get("shiftId").asString(), attendanceDate, attendanceDate);

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(checkIn.getBody().get("attendanceDate").asString())
                .isEqualTo(attendanceDate.toString());
        assertThat(checkIn.getBody().get("shiftCode").asString()).isEqualTo("NIGHT");
    }

    @Test
    void lockedPeriodBlocksSelfCheckInButHrCanCorrect() {
        Session admin = registerAndLogin("self-lock");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-lock-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Locked", "Employee");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> lock = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks",
                Map.of("year", today.getYear(), "month", today.getMonthValue()),
                admin.token());
        assertThat(lock.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(denied.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");

        ResponseEntity<JsonNode> corrected = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "PRESENT",
                        "checkInAt", today + "T09:15:00",
                        "checkOutAt", today + "T18:05:00",
                        "remarks", "HR entry in locked period"),
                admin.token());
        assertThat(corrected.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void checkInOnHolidayBecomesPresent() {
        Session admin = registerAndLogin("self-holiday");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "self-holiday-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Holiday", "Worker");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> holiday = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/holidays",
                Map.of("holidayDate", today.toString(), "holidayName", "Test Holiday"),
                admin.token());
        assertThat(holiday.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> checkIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(checkIn.getBody().get("status").asString()).isEqualTo("PRESENT");
    }
}
