package com.polar.hrms.lev;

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

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveRequestIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void applyCreatesPendingRequestWithWorkingDayCount() {
        Scenario scenario = setupScenario(POSTGRES, "req-apply", true);
        LocalDate monday = nextWorkingDay();
        if (monday.plusDays(1).getYear() != monday.getYear()) {
            monday = LocalDate.of(monday.getYear() + 1, 1, 1);
            while (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
                monday = monday.plusDays(1);
            }
        }
        if (monday.getDayOfWeek() == DayOfWeek.FRIDAY) {
            monday = monday.plusDays(3);
        }
        LocalDate tuesday = monday.plusDays(1);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), monday, tuesday,
                false, null, "Family function");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode request = response.getBody().get("request");
        assertThat(request.get("status").asString()).isEqualTo("PENDING");
        assertThat(request.get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat(request.get("employeeName").asString()).isEqualTo("Eli Employee");
        assertThat(request.get("leaveTypeCode").asString()).isEqualTo("CL");
        assertThat(response.getBody().get("approvals")).isEmpty();
    }

    @Test
    void crossYearRequestIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-cross-year", true);
        int year = LocalDate.now().getYear();
        LocalDate start = LocalDate.of(year, 12, 30);
        LocalDate end = start.plusDays(4);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), start, end,
                false, null, "Cross-year vacation");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_CROSS_YEAR_NOT_ALLOWED");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                start.getYear())).isEmpty();
    }

    @Test
    void applySkipsWeekendBetweenFridayAndMonday() {
        Scenario scenario = setupScenario(POSTGRES, "req-weekend", true);
        LocalDate friday = nextWorkingDay();
        while (friday.getDayOfWeek() != DayOfWeek.FRIDAY) {
            friday = friday.plusDays(1);
        }
        LocalDate monday = friday.plusDays(3);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), friday, monday,
                false, null, "Long weekend");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.00"));
    }

    @Test
    void applyCreatesHalfDayRequest() {
        Scenario scenario = setupScenario(POSTGRES, "req-half", true);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                true, "MORNING", "Doctor visit");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode request = response.getBody().get("request");
        assertThat(request.get("halfDay").asBoolean()).isTrue();
        assertThat(request.get("halfDaySide").asString()).isEqualTo("MORNING");
        assertThat(request.get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("0.50"));
    }

    @Test
    void halfDayWithoutSideIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-half-invalid", true);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                true, null, "Doctor visit");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_HALF_DAY_INVALID");
    }

    @Test
    void halfDayIsRejectedWhenPolicyDisallowsIt() {
        Scenario scenario = setupScenario(POSTGRES, "req-half-policy", false);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                true, "AFTERNOON", "Doctor visit");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_HALF_DAY_NOT_ALLOWED");
    }

    @Test
    void invalidDateRangeIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-range", true);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day.minusDays(1),
                false, null, "Wrong dates");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void overlappingRequestIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-overlap", true);
        LocalDate day = nextWorkingDay();

        assertThat(applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "First request").getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> second = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Second request");

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_OVERLAP");
    }

    @Test
    void attendanceStampBlocksLeaveApplication() {
        Scenario scenario = setupScenario(POSTGRES, "req-stamp", true);
        LocalDate day = nextWorkingDay();
        insertAttendanceStamp(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(), day);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Already worked");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_ATTENDANCE_CONFLICT");
    }

    @Test
    void lockedAttendancePeriodBlocksLeaveApplication() {
        Scenario scenario = setupScenario(POSTGRES, "req-lock", true);
        LocalDate day = nextWorkingDay();
        assertThat(lockAttendancePeriod(scenario.admin(), day).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Locked month");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");
    }

    @Test
    void requestLongerThanConfiguredWindowIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-window", true);
        LocalDate start = nextWorkingDay();
        LocalDate end = start.plusDays(31);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), start, end,
                false, null, "Too long");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_WINDOW");
    }

    @Test
    void requestStartingBeforeLookbackWindowIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "req-lookback", true);
        LocalDate start = LocalDate.now().minusDays(100);

        ResponseEntity<JsonNode> response = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), start, start,
                false, null, "Stale request");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_WINDOW");
    }

    @Test
    void previewReturnsServerCalculatedWorkingDays() {
        Scenario scenario = setupScenario(POSTGRES, "req-preview", true);
        // Anchor the range on a Monday so monday..wednesday is always three
        // working days, whatever weekday the suite runs on.
        LocalDate monday = nextWorkingDay();
        while (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
            monday = monday.plusDays(1);
        }
        LocalDate wednesday = monday.plusDays(2);

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/preview?leaveTypeId="
                        + scenario.leaveTypeId()
                        + "&startDate=" + monday
                        + "&endDate=" + wednesday
                        + "&halfDay=false",
                null,
                scenario.employee().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("3.00"));
        assertThat(response.getBody().get("workingDates")).hasSize(3);
    }

    @Test
    void employeeListShowsOwnRequestsOnly() {
        Scenario scenario = setupScenario(POSTGRES, "req-list", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Own request");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/leave/requests", null,
                scenario.employee().token());

        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().get("content")).hasSize(1);
        assertThat(list.getBody().get("content").get(0)
                .get("leaveRequestId").asString())
                .isEqualTo(requestId(applied));
    }

    @Test
    void employeeCannotReadAnotherEmployeesRequest() {
        Scenario first = setupScenario(POSTGRES, "req-other-a", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                first.employee(), first.leaveTypeId(), day, day,
                false, null, "Private request");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Scenario second = setupScenario(POSTGRES, "req-other-b", true);
        ResponseEntity<JsonNode> read = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId(applied),
                null,
                second.employee().token());

        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void inactiveLeaveTypeCannotBeUsed() {
        Scenario scenario = setupScenario(POSTGRES, "req-inactive", true);
        Map<String, Object> update = Map.of(
                "leaveTypeCode", "CL",
                "leaveTypeName", "Casual Leave",
                "paid", true,
                "active", false);
        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/types/" + scenario.leaveTypeId(),
                update,
                scenario.admin().token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);

        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> apply = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Inactive type");

        assertThat(apply.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(apply.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");
    }
}
