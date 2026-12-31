package com.polar.hrms.dashboard;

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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeDashboardIT extends DashboardITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void employeeWithAssignedShiftSeesTodayShift() {
        Session admin = registerAndLogin("dash-emp-shift");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-shift-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Eli", "Employee");
        String employeeId = findEmployeeId(admin, employee.email());
        JsonNode shift = createShift(
                admin, "DASH-DAY", "Dashboard Day", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        assign(admin, employeeId, shift.get("shiftId").asString(), LocalDate.now(), null);

        JsonNode dashboard = employeeDashboard(employee);

        JsonNode todayShift = dashboard.get("todayShift");
        assertThat(todayShift).isNotNull();
        assertThat(todayShift.get("shiftId").asString()).isEqualTo(shift.get("shiftId").asString());
        assertThat(todayShift.get("shiftCode").asString()).isEqualTo("DASH-DAY");
        assertThat(todayShift.get("isOvernight").asBoolean()).isFalse();
        assertThat(todayShift.get("endsAtNextDay").asBoolean()).isFalse();
        assertThat(todayShift.get("endsAtLocal").asString())
                .startsWith(LocalDate.now().toString());
    }

    @Test
    void employeeWithoutShiftGetsNullTodayShift() {
        Session admin = registerAndLogin("dash-emp-noshift");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-noshift-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Nora", "NoShift");

        JsonNode dashboard = employeeDashboard(employee);

        assertThat(dashboard.get("profile").get("employeeId").asString())
                .isEqualTo(findEmployeeId(admin, employee.email()));
        assertThat(isJsonNull(dashboard.get("todayShift"))).isTrue();
    }

    @Test
    void todayShiftReturnsActiveOvernightShift() {
        Session admin = registerAndLogin("dash-emp-night-active");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-night-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Nina", "Night");
        String employeeId = findEmployeeId(admin, employee.email());
        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));
        JsonNode day = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5));
        ZoneId zone = switchTimezone(
                admin, time -> time.isBefore(LocalTime.of(6, 0)));
        LocalDate today = LocalDate.now(zone);
        assign(admin, employeeId, night.get("shiftId").asString(),
                today.minusDays(1), today.minusDays(1));
        assign(admin, employeeId, day.get("shiftId").asString(), today, null);

        JsonNode todayShift = employeeDashboard(employee).get("todayShift");

        assertThat(todayShift.get("shiftCode").asString()).isEqualTo("NIGHT");
        assertThat(todayShift.get("isOvernight").asBoolean()).isTrue();
        assertThat(todayShift.get("endsAtNextDay").asBoolean()).isTrue();
        assertThat(todayShift.get("endsAtLocal").asString()).startsWith(today.toString());
    }

    @Test
    void todayShiftReturnsTodayShiftAfterOvernight() {
        Session admin = registerAndLogin("dash-emp-night-over");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-night-over-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Noah", "Morning");
        String employeeId = findEmployeeId(admin, employee.email());
        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));
        JsonNode day = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00",
                List.of(1, 2, 3, 4, 5));
        ZoneId zone = switchTimezone(
                admin, time -> !time.isBefore(LocalTime.of(6, 0)));
        LocalDate today = LocalDate.now(zone);
        assign(admin, employeeId, night.get("shiftId").asString(),
                today.minusDays(1), today.minusDays(1));
        assign(admin, employeeId, day.get("shiftId").asString(), today, null);

        JsonNode todayShift = employeeDashboard(employee).get("todayShift");

        assertThat(todayShift.get("shiftCode").asString()).isEqualTo("DAY");
        assertThat(todayShift.get("isOvernight").asBoolean()).isFalse();
        assertThat(todayShift.get("endsAtNextDay").asBoolean()).isFalse();
        assertThat(todayShift.get("endsAtLocal").asString()).startsWith(today.toString());
    }

    @Test
    void canCheckInDuringActiveOvernightShift() {
        Session admin = registerAndLogin("dash-emp-night-checkin");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-night-checkin-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Nora", "CheckIn");
        String employeeId = findEmployeeId(admin, employee.email());
        JsonNode night = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00",
                List.of(1, 2, 3, 4, 5, 6, 7));
        ZoneId zone = switchTimezone(
                admin, time -> time.isBefore(LocalTime.of(6, 0)));
        LocalDate today = LocalDate.now(zone);
        LocalDate yesterday = today.minusDays(1);
        assign(admin, employeeId, night.get("shiftId").asString(), yesterday, yesterday);

        ResponseEntity<JsonNode> checkedIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkedIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode attendance = employeeDashboard(employee).get("todayAttendance");
        assertThat(attendance.get("attendanceDate").asString()).isEqualTo(yesterday.toString());
        assertThat(attendance.get("status").asString()).isEqualTo("PRESENT");
        assertThat(attendance.get("canCheckIn").asBoolean()).isFalse();
        assertThat(attendance.get("canCheckOut").asBoolean()).isTrue();
    }

    @Test
    void employeeDashboardUsesConstantQueries() {
        Session admin = registerAndLogin("dash-emp-queries");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-query-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Quinn", "History");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate today = LocalDate.now();
        insertAttendanceStamp(POSTGRES, admin.tenantId(), employeeId, today);
        long withOneRow = dashboardQueryCount(employee, "employee");

        for (int index = 1; index < 20; index++) {
            insertAttendanceStamp(
                    POSTGRES, admin.tenantId(), employeeId, today.minusDays(index));
        }
        long withTwentyRows = dashboardQueryCount(employee, "employee");

        // The employee view reads profile, shift (including rotation and swap
        // resolution), attendance, balance, and leave sections; the count is a
        // small constant, independent of history rows.
        assertThat(withTwentyRows).isEqualTo(withOneRow);
        assertThat(withOneRow).isLessThan(30);
    }

    @Test
    void todayAttendanceReflectsCheckInAndCheckOutState() {
        Session admin = registerAndLogin("dash-emp-attendance");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-att-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Ada", "Attendance");

        JsonNode before = employeeDashboard(employee).get("todayAttendance");
        assertThat(before.get("status").asString()).isEqualTo("NOT_MARKED");
        assertThat(before.get("canCheckIn").asBoolean()).isTrue();
        assertThat(before.get("canCheckOut").asBoolean()).isFalse();

        ResponseEntity<JsonNode> checkedIn = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-in", Map.of(), employee.token());
        assertThat(checkedIn.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode afterCheckIn = employeeDashboard(employee).get("todayAttendance");
        assertThat(afterCheckIn.get("status").asString()).isEqualTo("PRESENT");
        assertThat(afterCheckIn.get("canCheckIn").asBoolean()).isFalse();
        assertThat(afterCheckIn.get("canCheckOut").asBoolean()).isTrue();

        ResponseEntity<JsonNode> checkedOut = exchange(
                HttpMethod.POST, "/api/v1/attendance/check-out", Map.of(), employee.token());
        assertThat(checkedOut.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode afterCheckOut = employeeDashboard(employee).get("todayAttendance");
        assertThat(afterCheckOut.get("canCheckIn").asBoolean()).isFalse();
        assertThat(afterCheckOut.get("canCheckOut").asBoolean()).isFalse();
        assertThat(afterCheckOut.get("workedMinutes").isNull()).isFalse();
    }

    @Test
    void leaveBalancesUseCurrentYearOnlyAndOwnRequests() {
        Session admin = registerAndLogin("dash-emp-leave");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-leave-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Lea", "Balance");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(admin, leaveTypeId,
                new BigDecimal("12.00"), true, null, null);
        int year = LocalDate.now().getYear();
        assertThat(initializeLeaveBalances(admin, year).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(initializeLeaveBalances(admin, year - 1).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> applied = applyLeave(
                employee, leaveTypeId, nextWorkingDay(), nextWorkingDay(),
                false, null, "Own dashboard leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode dashboard = employeeDashboard(employee);

        assertThat(dashboard.get("leaveBalances").size()).isEqualTo(1);
        JsonNode balance = dashboard.get("leaveBalances").get(0);
        assertThat(balance.get("leaveTypeId").asString()).isEqualTo(leaveTypeId);
        assertThat(balance.get("balanceDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat(balance.get("annualEntitlementDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat(dashboard.get("pendingLeaveRequests").asLong()).isEqualTo(1);
        assertThat(dashboard.get("recentLeaveRequests").size()).isEqualTo(1);
        assertThat(dashboard.get("recentLeaveRequests").get(0).get("status").asString())
                .isEqualTo("PENDING");
        assertThat(dashboard.get("recentLeaveRequests").get(0).get("leaveTypeCode").asString())
                .isEqualTo("CL");
    }

    /**
     * BE-005: the month tile row must show the late/early counts the attendance
     * summary already computes, instead of a narrower projection that drops them.
     */
    @Test
    void monthAttendanceIncludesLateAndEarlyCounts() {
        Session admin = registerAndLogin("dash-emp-late-early");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-late-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Lea", "Late");

        ResponseEntity<JsonNode> summary = exchange(
                HttpMethod.GET, "/api/v1/attendance/summary", null, employee.token());
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode month = employeeDashboard(employee).get("monthAttendance");
        assertThat(month.get("lateDays").asInt())
                .isEqualTo(summary.getBody().get("lateCount").asInt());
        assertThat(month.get("earlyDepartures").asInt())
                .isEqualTo(summary.getBody().get("earlyDepartureCount").asInt());
    }

    @Test
    void pendingLeaveRequestsCountOnlyOwnRequests() {
        Session admin = registerAndLogin("dash-emp-own");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-own-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Owen", "Own");
        Session other = createTenantUserWithRole(
                POSTGRES, admin, "dash-emp-other-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Olla", "Other");
        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(admin, leaveTypeId,
                new BigDecimal("12.00"), true, null, null);
        assertThat(applyLeave(employee, leaveTypeId, nextWorkingDay(), nextWorkingDay(),
                false, null, "Mine leave").getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applyLeave(other, leaveTypeId, nextWorkingDay(), nextWorkingDay(),
                false, null, "Theirs leave").getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode dashboard = employeeDashboard(employee);

        assertThat(dashboard.get("pendingLeaveRequests").asLong()).isEqualTo(1);
        assertThat(dashboard.get("recentLeaveRequests").size()).isEqualTo(1);
    }

    @Test
    void userWithoutEmployeeRecordGetsCanLinkFalse() {
        Session admin = registerAndLogin("dash-emp-nolink");
        Session user = createTenantUserWithoutEmployee(
                admin,
                "dash-nolink-" + admin.slug() + "@example.com",
                "EMPLOYEE",
                "No",
                "Link");

        ResponseEntity<JsonNode> response = dashboard(user, "employee");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().get("canLink").asBoolean()).isFalse();
    }

    @Test
    void employeeSeesOnlyOwnTenantData() {
        Session adminA = registerAndLogin("dash-emp-tenant-a");
        Session employeeA = createTenantUserWithRole(
                POSTGRES, adminA, "dash-emp-a-" + adminA.slug() + "@example.com",
                "EMPLOYEE", "Ann", "Alpha");
        String employeeAId = findEmployeeId(adminA, employeeA.email());
        JsonNode shiftA = createShift(
                adminA, "A-SHIFT", "A Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        assign(adminA, employeeAId, shiftA.get("shiftId").asString(), LocalDate.now(), null);

        Session adminB = registerAndLogin("dash-emp-tenant-b");
        Session employeeB = createTenantUserWithRole(
                POSTGRES, adminB, "dash-emp-b-" + adminB.slug() + "@example.com",
                "EMPLOYEE", "Bob", "Beta");
        String employeeBId = findEmployeeId(adminB, employeeB.email());
        JsonNode shiftB = createShift(
                adminB, "B-SHIFT", "B Shift", "10:00:00", "19:00:00", List.of(1, 2, 3, 4, 5));
        assign(adminB, employeeBId, shiftB.get("shiftId").asString(), LocalDate.now(), null);

        JsonNode dashboardA = employeeDashboard(employeeA);

        assertThat(dashboardA.get("profile").get("employeeId").asString())
                .isEqualTo(employeeAId);
        assertThat(dashboardA.get("todayShift").get("shiftCode").asString())
                .isEqualTo("A-SHIFT");
    }
}
