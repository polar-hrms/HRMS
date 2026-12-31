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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AdminDashboardIT extends DashboardITSupport {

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
    void fullTenantAdminDashboardAggregatesEverySection() {
        Session admin = registerAndLogin("dash-admin-full");
        LocalDate today = LocalDate.now();

        Session present = createTenantUserWithRole(
                POSTGRES, admin, "dash-e1-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Eva", "One");
        Session wfh = createTenantUserWithRole(
                POSTGRES, admin, "dash-e2-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Wes", "Two");
        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance/check-in",
                Map.of(), present.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance/check-in",
                Map.of("workFromHome", true), wfh.token()).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        String inactive = createEmployee(
                admin, "dash-e3-" + admin.slug() + "@example.com", "Ina", "Three");
        updateEmploymentStatus(admin, inactive, "INACTIVE");
        String notice = createEmployee(
                admin, "dash-e4-" + admin.slug() + "@example.com", "Nate", "Four");
        updateEmploymentStatus(admin, notice, "ON_NOTICE");

        String notMarked = createEmployee(
                admin, "dash-e5-" + admin.slug() + "@example.com", "Nora", "Five");
        String weeklyOff = createEmployee(
                admin, "dash-e6-" + admin.slug() + "@example.com", "Wade", "Six");
        String holiday = createEmployee(
                admin, "dash-e7-" + admin.slug() + "@example.com", "Hana", "Seven");
        String absent = createEmployee(
                admin, "dash-e8-" + admin.slug() + "@example.com", "Abe", "Eight");
        insertAttendanceStatus(POSTGRES, admin.tenantId(), notMarked, today, "NOT_MARKED");
        insertAttendanceStatus(POSTGRES, admin.tenantId(), weeklyOff, today, "WEEKLY_OFF");
        insertAttendanceStatus(POSTGRES, admin.tenantId(), holiday, today, "HOLIDAY");
        insertAttendanceStatus(POSTGRES, admin.tenantId(), absent, today, "ABSENT");

        createHoliday(admin, today.plusDays(10), "Dashboard Day");

        JsonNode type = createLeaveType(admin, "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(
                admin, leaveTypeId, new java.math.BigDecimal("12.00"), true, null, null);

        ResponseEntity<JsonNode> pending = applyLeave(
                present, leaveTypeId, nextWorkingDay(), nextWorkingDay(),
                false, null, "Pending dashboard leave");
        assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> approved = applyLeave(
                wfh, leaveTypeId, nextWorkingDay().plusWeeks(3),
                nextWorkingDay().plusWeeks(3), false, null, "Approved dashboard leave");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(approveLeave(admin, requestId(approved), "Approved").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        JsonNode dashboard = adminDashboard(admin);

        assertThat(dashboard.get("today").asString()).isEqualTo(today.toString());
        assertThat(dashboard.get("timezone").asString()).isNotBlank();

        JsonNode setup = dashboard.get("setupProgress");
        // Includes the auto-provisioned administrator profile.
        assertThat(setup.get("employees").asLong()).isEqualTo(9);
        assertThat(setup.get("leaveTypes").asLong()).isEqualTo(1);

        JsonNode employees = dashboard.get("employees");
        assertThat(employees.get("totalEmployees").asLong()).isEqualTo(9);
        assertThat(employees.get("activeEmployees").asLong()).isEqualTo(7);
        assertThat(employees.get("inactiveEmployees").asLong()).isEqualTo(1);
        assertThat(employees.get("onNoticeEmployees").asLong()).isEqualTo(1);
        assertThat(employees.get("terminatedEmployees").asLong()).isZero();
        // BE-002: the visible cards always reconcile to the total.
        assertThat(
                employees.get("activeEmployees").asLong()
                        + employees.get("inactiveEmployees").asLong()
                        + employees.get("onNoticeEmployees").asLong()
                        + employees.get("terminatedEmployees").asLong())
                .isEqualTo(employees.get("totalEmployees").asLong());

        // New workforce sections: joiners, twelve-month trend, department
        // overview, and the upcoming leave list.
        assertThat(dashboard.get("newJoinersThisMonth").asLong()).isGreaterThanOrEqualTo(1);
        JsonNode employeeTrend = dashboard.get("employeeTrend");
        assertThat(employeeTrend.size()).isEqualTo(12);
        JsonNode latestTrend = employeeTrend.get(11);
        assertThat(latestTrend.get("month").asString()).isEqualTo(today.withDayOfMonth(1).toString());
        assertThat(latestTrend.get("totalEmployees").asLong())
                .isEqualTo(employees.get("totalEmployees").asLong());
        assertThat(latestTrend.get("activeEmployees").asLong())
                .isEqualTo(employees.get("activeEmployees").asLong());
        assertThat(dashboard.get("departmentOverview").isArray()).isTrue();
        JsonNode upcomingLeaves = dashboard.get("upcomingLeaves");
        assertThat(upcomingLeaves.size()).isEqualTo(2);
        // Earliest start first, and PENDING requests are included alongside
        // APPROVED ones.
        assertThat(upcomingLeaves.get(0).get("status").asString()).isEqualTo("PENDING");
        assertThat(upcomingLeaves.get(0).get("startDate").asString())
                .isLessThanOrEqualTo(upcomingLeaves.get(1).get("startDate").asString());
        for (JsonNode row : upcomingLeaves) {
            assertThat(row.get("leaveRequestId").asString()).isNotBlank();
            assertThat(row.get("employeeName").asString()).isNotBlank();
            assertThat(row.get("leaveTypeName").asString()).isEqualTo("Casual Leave");
            assertThat(row.get("status").asString()).isIn("PENDING", "APPROVED");
            assertThat(row.get("startDate").asString()).isNotBlank();
            assertThat(row.get("endDate").asString()).isNotBlank();
        }

        JsonNode attendance = dashboard.get("attendanceToday");
        assertThat(attendance.get("date").asString()).isEqualTo(today.toString());
        assertThat(attendance.get("present").asLong())
                .isEqualTo(attendanceCount(admin.tenantId(), today, "PRESENT")
                        + attendanceCount(admin.tenantId(), today, "WORK_FROM_HOME"));
        assertThat(attendance.get("present").asLong()).isEqualTo(2);
        assertThat(attendance.get("absent").asLong()).isEqualTo(1);
        assertThat(attendance.get("onLeave").asLong()).isZero();
        assertThat(attendance.get("weeklyOff").asLong()).isEqualTo(1);
        assertThat(attendance.get("holiday").asLong()).isEqualTo(1);
        // The administrator has no attendance row today, so the derived
        // remainder is the seeded NOT_MARKED employee plus the administrator.
        assertThat(attendance.get("notMarked").asLong()).isEqualTo(2);

        JsonNode trend = dashboard.get("attendanceTrend");
        assertThat(trend.size()).isEqualTo(7);
        assertThat(trend.get(6).get("date").asString()).isEqualTo(today.toString());
        assertThat(trend.get(6).get("present").asLong())
                .isEqualTo(attendance.get("present").asLong());
        assertThat(trend.get(6).get("notMarked").asLong())
                .isEqualTo(attendance.get("notMarked").asLong());

        JsonNode leaveByType = dashboard.get("leaveByType");
        long requestsByType = 0;
        for (JsonNode row : leaveByType) {
            requestsByType += row.get("requests").asLong();
        }
        // The leave approved in this test starts three weeks from now (which may
        // be next month); it still counts because it was approved this month.
        assertThat(leaveByType).hasSize(1);
        assertThat(leaveByType.get(0).get("leaveTypeName").asString()).isEqualTo("Casual Leave");
        assertThat(leaveByType.get(0).get("requests").asLong()).isEqualTo(1);
        assertThat(leaveByType.get(0).get("days").decimalValue()).isEqualByComparingTo("1");
        assertThat(requestsByType).isEqualTo(dashboard.get("leave").get("approvedThisMonth").asLong());

        JsonNode leave = dashboard.get("leave");
        assertThat(leave.get("pendingApprovals").asLong())
                .isEqualTo(pendingLeaveCount(admin.tenantId()));
        assertThat(leave.get("pendingApprovals").asLong()).isEqualTo(1);
        assertThat(leave.get("approvedThisMonth").asLong())
                .isEqualTo(approvedLeaveReviewedInMonthCount(
                        admin.tenantId(), today, dashboard.get("timezone").asString()));
        assertThat(leave.get("approvedThisMonth").asLong()).isEqualTo(1);
        assertThat(leave.get("employeesOnLeaveToday").asLong())
                .isEqualTo(employeesOnLeaveTodayCount(admin.tenantId(), today));

        List<String> holidayNames = new ArrayList<>();
        dashboard.get("upcomingHolidays").forEach(node ->
                holidayNames.add(node.get("holidayName").asString()));
        assertThat(holidayNames).contains("Dashboard Day");

        assertThat(dashboard.get("pendingRegularizations").asLong()).isZero();

        JsonNode activity = dashboard.get("recentActivity");
        assertThat(activity.size()).isBetween(1, 20);
        List<String> eventTypes = new ArrayList<>();
        activity.forEach(node -> eventTypes.add(node.get("eventType").asString()));
        assertThat(eventTypes).contains(
                "EMPLOYEE_CREATED", "EMPLOYEE_DEACTIVATED", "LEAVE_APPLIED", "LEAVE_APPROVED");
        for (int index = 1; index < activity.size(); index++) {
            assertThat(activity.get(index - 1).get("occurredAt").asString())
                    .isGreaterThanOrEqualTo(activity.get(index).get("occurredAt").asString());
        }
    }

    @Test
    void leaveByTypeUsesApprovalMonthAndTenantTimezoneBoundary() {
        Session admin = registerAndLogin("dash-leave-by-type");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-leave-type-emp-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Lea", "Type");
        JsonNode casualType = createLeaveType(admin, "CL", "Casual Leave", true);
        String casualId = casualType.get("leaveTypeId").asString();
        createLeavePolicy(admin, casualId, new java.math.BigDecimal("12.00"), true, null, null);
        JsonNode sickType = createLeaveType(admin, "SL", "Sick Leave", true);
        String sickId = sickType.get("leaveTypeId").asString();
        createLeavePolicy(admin, sickId, new java.math.BigDecimal("12.00"), true, null, null);

        // Both requests start in a later month; they qualify because they are
        // approved in the current tenant-local month.
        LocalDate first = firstWorkingDayOfNextMonth();
        ResponseEntity<JsonNode> casual = applyLeave(
                employee, casualId, first, first, false, null, "Next month casual leave");
        assertThat(casual.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(approveLeave(admin, requestId(casual), "Approved").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        LocalDate second = nextWorkingDayAfter(first);
        ResponseEntity<JsonNode> sick = applyLeave(
                employee, sickId, second, second, false, null, "Next month sick leave");
        assertThat(sick.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(approveLeave(admin, requestId(sick), "Approved").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        // A pending request is excluded even when it starts in the current month.
        LocalDate currentMonthDay = nextWorkingDay();
        if (currentMonthDay.getMonthValue() != LocalDate.now().getMonthValue()) {
            currentMonthDay = LocalDate.now().withDayOfMonth(1);
            while (currentMonthDay.getDayOfWeek() == DayOfWeek.SATURDAY
                    || currentMonthDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
                currentMonthDay = currentMonthDay.plusDays(1);
            }
            if (currentMonthDay.getMonthValue() != LocalDate.now().getMonthValue()
                    || currentMonthDay.isBefore(LocalDate.now())) {
                currentMonthDay = null;
            }
        }
        if (currentMonthDay != null) {
            ResponseEntity<JsonNode> pending = applyLeave(
                    employee, casualId, currentMonthDay, currentMonthDay,
                    false, null, "Pending current month leave");
            assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        JsonNode dashboard = adminDashboard(admin);
        assertThat(dashboard.get("leave").get("approvedThisMonth").asLong()).isEqualTo(2);
        JsonNode rows = dashboard.get("leaveByType");
        assertThat(rows).hasSize(2);
        long requestSum = 0;
        for (JsonNode row : rows) {
            requestSum += row.get("requests").asLong();
            assertThat(row.get("days").decimalValue()).isEqualByComparingTo("1");
            assertThat(row.get("requests").asLong()).isEqualTo(1);
            assertThat(row.get("leaveTypeName").asString()).isIn("Casual Leave", "Sick Leave");
        }
        assertThat(requestSum).isEqualTo(2);

        // Approval timestamp just before the tenant-local month start is excluded.
        String timezone = dashboard.get("timezone").asString();
        String sickRequestId = requestId(sick);
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_lev.lev_leave_requests
                SET reviewed_at = ((date_trunc('month', now() AT TIME ZONE ?) - interval '1 second')
                                   AT TIME ZONE ?)
                WHERE leave_request_id = ?::uuid
                """, timezone, timezone, sickRequestId);
        JsonNode beforeBoundary = adminDashboard(admin);
        assertThat(beforeBoundary.get("leave").get("approvedThisMonth").asLong()).isEqualTo(1);
        assertThat(beforeBoundary.get("leaveByType")).hasSize(1);

        // Exactly at the tenant-local month start is included.
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_lev.lev_leave_requests
                SET reviewed_at = (date_trunc('month', now() AT TIME ZONE ?) AT TIME ZONE ?)
                WHERE leave_request_id = ?::uuid
                """, timezone, timezone, sickRequestId);
        JsonNode atBoundary = adminDashboard(admin);
        assertThat(atBoundary.get("leave").get("approvedThisMonth").asLong()).isEqualTo(2);
        assertThat(atBoundary.get("leaveByType")).hasSize(2);
    }

    private static LocalDate firstWorkingDayOfNextMonth() {
        LocalDate date = LocalDate.now().plusMonths(1).withDayOfMonth(1);
        return nextWorkingDayAfter(date.minusDays(1));
    }

    private static LocalDate nextWorkingDayAfter(LocalDate date) {
        LocalDate next = date.plusDays(1);
        while (next.getDayOfWeek() == DayOfWeek.SATURDAY
                || next.getDayOfWeek() == DayOfWeek.SUNDAY) {
            next = next.plusDays(1);
        }
        return next;
    }

    @Test
    void emptyTenantReturnsZerosAndOnlyRegistrationActivity() {
        Session admin = registerAndLogin("dash-admin-empty");

        JsonNode dashboard = adminDashboard(admin);

        JsonNode setup = dashboard.get("setupProgress");
        assertThat(setup.get("employees").asLong()).isEqualTo(1);
        assertThat(setup.get("departments").asLong()).isZero();
        assertThat(setup.get("leaveTypes").asLong()).isZero();
        assertThat(setup.get("shifts").asLong()).isZero();

        JsonNode trend = dashboard.get("attendanceTrend");
        assertThat(trend.size()).isEqualTo(7);
        assertThat(trend.get(6).get("date").asString()).isEqualTo(LocalDate.now().toString());
        for (JsonNode point : trend) {
            assertThat(point.get("present").asLong()).isZero();
            // The administrator profile is the one active employee and has no rows.
            assertThat(point.get("notMarked").asLong()).isEqualTo(1);
        }
        assertThat(dashboard.get("leaveByType")).isEmpty();

        assertThat(dashboard.get("employees").get("totalEmployees").asLong()).isEqualTo(1);
        assertThat(dashboard.get("employees").get("activeEmployees").asLong()).isEqualTo(1);
        assertThat(dashboard.get("newJoinersThisMonth").asLong()).isGreaterThanOrEqualTo(1);
        JsonNode emptyTrend = dashboard.get("employeeTrend");
        assertThat(emptyTrend.size()).isEqualTo(12);
        assertThat(emptyTrend.get(11).get("totalEmployees").asLong()).isEqualTo(1);
        assertThat(emptyTrend.get(11).get("activeEmployees").asLong()).isEqualTo(1);
        assertThat(dashboard.get("departmentOverview")).isEmpty();
        assertThat(dashboard.get("upcomingLeaves")).isEmpty();
        assertThat(dashboard.get("employees").get("terminatedEmployees").asLong()).isZero();
        assertThat(dashboard.get("attendanceToday").get("present").asLong()).isZero();
        assertThat(dashboard.get("attendanceToday").get("absent").asLong()).isZero();
        assertThat(dashboard.get("attendanceToday").get("notMarked").asLong()).isEqualTo(1);
        assertThat(dashboard.get("leave").get("pendingApprovals").asLong()).isZero();
        assertThat(dashboard.get("leave").get("approvedThisMonth").asLong()).isZero();
        assertThat(dashboard.get("upcomingHolidays")).isEmpty();
        assertThat(dashboard.get("pendingRegularizations").asLong()).isZero();
        // Registration writes the tenant event and the administrator profile
        // event; sign-in writes AUTH_LOGIN_SUCCESS (WF-AUTH-001).
        JsonNode emptyActivity = dashboard.get("recentActivity");
        assertThat(emptyActivity.size()).isEqualTo(3);
        List<String> emptyEventTypes = new ArrayList<>();
        emptyActivity.forEach(node -> emptyEventTypes.add(node.get("eventType").asString()));
        assertThat(emptyEventTypes).containsExactlyInAnyOrder(
                "TENANT_CREATED", "EMPLOYEE_CREATED", "AUTH_LOGIN_SUCCESS");
    }

    @Test
    void newWorkforceSectionsAreTenantScoped() {
        Session adminA = registerAndLogin("dash-new-a");
        ResponseEntity<JsonNode> department = exchange(
                HttpMethod.POST,
                "/api/v1/org/departments",
                Map.of("departmentCode", "ENG", "departmentName", "Engineering"),
                adminA.token());
        assertThat(department.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String departmentId = department.getBody().get("departmentId").asString();
        ResponseEntity<JsonNode> emptyDepartment = exchange(
                HttpMethod.POST,
                "/api/v1/org/departments",
                Map.of("departmentCode", "OPS", "departmentName", "Operations"),
                adminA.token());
        assertThat(emptyDepartment.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Map<String, Object> body = new java.util.HashMap<>();
        body.put("firstName", "Uma");
        body.put("lastName", "Engineer");
        body.put("officialEmail", "dash-new-a-eng-" + adminA.slug() + "@example.com");
        body.put("dateOfJoining", LocalDate.now().toString());
        body.put("departmentId", departmentId);
        body.put("contactNumber", "+91 90000 00000");
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, adminA.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Session adminB = registerAndLogin("dash-new-b");

        JsonNode dashboardA = adminDashboard(adminA);
        JsonNode dashboardB = adminDashboard(adminB);

        JsonNode departmentsA = dashboardA.get("departmentOverview");
        assertThat(departmentsA.size()).isEqualTo(2);
        assertThat(departmentsA.get(0).get("departmentName").asString()).isEqualTo("Engineering");
        assertThat(departmentsA.get(0).get("employeeCount").asLong()).isEqualTo(1);
        assertThat(departmentsA.get(1).get("departmentName").asString()).isEqualTo("Operations");
        assertThat(departmentsA.get(1).get("employeeCount").asLong()).isZero();
        assertThat(dashboardB.get("departmentOverview")).isEmpty();
        assertThat(dashboardA.get("employeeTrend").get(11).get("totalEmployees").asLong())
                .isEqualTo(2);
        assertThat(dashboardB.get("employeeTrend").get(11).get("totalEmployees").asLong())
                .isEqualTo(1);
        assertThat(dashboardA.get("newJoinersThisMonth").asLong()).isEqualTo(2);
        assertThat(dashboardB.get("newJoinersThisMonth").asLong()).isEqualTo(1);
    }

    @Test
    void upcomingLeavesIsTenantScopedAndOrderedSoonestFirst() {
        Session adminA = registerAndLogin("dash-upcoming-a");
        Session employeeA = createTenantUserWithRole(
                POSTGRES, adminA, "dash-upcoming-emp-" + adminA.slug() + "@example.com",
                "EMPLOYEE", "Uma", "Upcoming");
        JsonNode typeA = createLeaveType(adminA, "CL", "Casual Leave", true);
        String leaveTypeIdA = typeA.get("leaveTypeId").asString();
        createLeavePolicy(
                adminA, leaveTypeIdA, new java.math.BigDecimal("12.00"), true, null, null);
        Session adminB = registerAndLogin("dash-upcoming-b");
        JsonNode typeB = createLeaveType(adminB, "CL", "Casual Leave", true);
        createLeavePolicy(
                adminB, typeB.get("leaveTypeId").asString(),
                new java.math.BigDecimal("12.00"), true, null, null);

        ResponseEntity<JsonNode> created = applyLeave(
                employeeA, leaveTypeIdA, nextWorkingDay(), nextWorkingDay(),
                false, null, "Tenant A upcoming leave");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode dashboardA = adminDashboard(adminA);
        JsonNode dashboardB = adminDashboard(adminB);

        assertThat(dashboardA.get("upcomingLeaves").size()).isEqualTo(1);
        assertThat(dashboardA.get("upcomingLeaves").get(0).get("status").asString())
                .isEqualTo("PENDING");
        assertThat(dashboardA.get("upcomingLeaves").get(0).get("employeeName").asString())
                .isEqualTo("Uma Upcoming");
        assertThat(dashboardB.get("upcomingLeaves")).isEmpty();
    }

    @Test
    void presentTodayMatchesRawRecordsIncludingWeeklyOffAndHoliday() {
        Session admin = registerAndLogin("dash-admin-present");
        LocalDate today = LocalDate.now();
        String presentEmployee = createEmployee(
                admin, "dash-present-" + admin.slug() + "@example.com", "Pat", "Present");
        String offEmployee = createEmployee(
                admin, "dash-off-" + admin.slug() + "@example.com", "Wendy", "Off");
        String holidayEmployee = createEmployee(
                admin, "dash-holiday-" + admin.slug() + "@example.com", "Holly", "Day");
        insertAttendanceStamp(POSTGRES, admin.tenantId(), presentEmployee, today);
        insertAttendanceStatus(POSTGRES, admin.tenantId(), offEmployee, today, "WEEKLY_OFF");
        insertAttendanceStatus(POSTGRES, admin.tenantId(), holidayEmployee, today, "HOLIDAY");

        JsonNode attendance = adminDashboard(admin).get("attendanceToday");

        assertThat(attendance.get("present").asLong())
                .isEqualTo(attendanceCount(admin.tenantId(), today, "PRESENT"));
        assertThat(attendance.get("present").asLong()).isEqualTo(1);
        assertThat(attendance.get("weeklyOff").asLong())
                .isEqualTo(attendanceCount(admin.tenantId(), today, "WEEKLY_OFF"));
        assertThat(attendance.get("holiday").asLong())
                .isEqualTo(attendanceCount(admin.tenantId(), today, "HOLIDAY"));
    }

    @Test
    void presentAndHalfDayAreSeparate() {
        Session admin = registerAndLogin("dash-admin-split");
        LocalDate today = LocalDate.now();
        String present = createEmployee(
                admin, "dash-split-present-" + admin.slug() + "@example.com",
                "Pat", "Present");
        String workFromHome = createEmployee(
                admin, "dash-split-wfh-" + admin.slug() + "@example.com",
                "Wes", "Home");
        String halfDay = createEmployee(
                admin, "dash-split-half-" + admin.slug() + "@example.com",
                "Hana", "Half");
        insertAttendanceStamp(POSTGRES, admin.tenantId(), present, today);
        insertAttendancePresence(
                POSTGRES, admin.tenantId(), workFromHome, today, "WORK_FROM_HOME");
        insertAttendancePresence(
                POSTGRES, admin.tenantId(), halfDay, today, "HALF_DAY");

        JsonNode attendance = adminDashboard(admin).get("attendanceToday");

        assertThat(attendance.get("present").asLong()).isEqualTo(2);
        assertThat(attendance.get("workFromHome").asLong()).isEqualTo(1);
        assertThat(attendance.get("halfDays").asLong()).isEqualTo(1);
        assertThat(attendance.get("absent").asLong()).isZero();
    }

    @Test
    void recentActivityIsDeduplicatedByEvent() {
        Session admin = registerAndLogin("dash-admin-activity");
        String employeeId = createEmployee(
                admin, "dash-activity-" + admin.slug() + "@example.com",
                "Ada", "Activity");
        updateEmploymentStatus(admin, employeeId, "INACTIVE");
        updateEmploymentStatus(admin, employeeId, "ACTIVE");

        JsonNode first = adminDashboard(admin).get("recentActivity");
        long forEmployee = 0;
        for (JsonNode event : first) {
            if (!event.get("referenceId").isNull()
                    && employeeId.equals(event.get("referenceId").asString())) {
                forEmployee++;
            }
        }
        // Create plus two status changes, all in the same minute, stay separate rows.
        assertThat(forEmployee).isEqualTo(3);

        boolean inactive = false;
        for (int index = 0; index < 23; index++) {
            inactive = !inactive;
            updateEmploymentStatus(admin, employeeId, inactive ? "INACTIVE" : "ACTIVE");
        }

        JsonNode capped = adminDashboard(admin).get("recentActivity");
        assertThat(capped.size()).isEqualTo(20);
    }

    @Test
    void upcomingHolidaysDeduplicatedAcrossLocations() {
        Session admin = registerAndLogin("dash-admin-holiday-dedupe");
        String suffix = admin.tenantId().toString().substring(0, 8);
        String branch = createBranch(admin, "HB-" + suffix, "Holiday Branch");
        String location = createWorkLocation(
                admin, branch, "HL-" + suffix, "Holiday Location");
        LocalDate date = LocalDate.now().plusDays(14);
        createHoliday(admin, date, "Global Founders Day");
        createHoliday(admin, date, "Location Founders Day", location);

        JsonNode holidays = adminDashboard(admin).get("upcomingHolidays");

        long onDate = 0;
        for (JsonNode holiday : holidays) {
            if (date.toString().equals(holiday.get("holidayDate").asString())) {
                onDate++;
            }
        }
        assertThat(onDate).isEqualTo(1);
    }

    @Test
    void adminDashboardUsesConstantQueries() {
        Session admin = registerAndLogin("dash-admin-queries");
        // This test checks the query count for a large workforce; move the
        // tenant to the unlimited plan so the 50-employee fixture is allowed
        // (WF-TENANT-003 plan limits apply on the default FREE plan).
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_tenant.tenant_subscriptions
                SET plan_id = (SELECT plan_id FROM polar_sys.sys_subscription_plans
                               WHERE code = 'ENTERPRISE')
                WHERE tenant_id = ?
                """, admin.tenantId());
        createEmployee(
                admin, "dash-query-1-" + admin.slug() + "@example.com",
                "Quinn", "One");
        long withOneEmployee = dashboardQueryCount(admin, "admin");

        for (int index = 2; index <= 50; index++) {
            createEmployee(
                    admin, "dash-query-" + index + "-" + admin.slug() + "@example.com",
                    "Quinn", "Employee" + index);
        }
        long withFiftyEmployees = dashboardQueryCount(admin, "admin");

        // The audit actor-name lookup is one batched query, so the total may differ
        // by at most one statement and must never grow per employee.
        assertThat(withFiftyEmployees - withOneEmployee).isLessThanOrEqualTo(1);
        // Phase 10-D adds the seven-day trend, leave-by-type and setup counts
        // (now including designations and work locations). Every addition is
        // one constant query; none scales with the roster, which is what this
        // bound protects. WF-DASH-004 adds four constant work-queue counts
        // (overtime, missing punches, probation due, open exits). Task 2 adds
        // two constant queries per tenant request for subscription enforcement
        // (the live subscription row and its plan); neither scales with the roster.
        assertThat(withOneEmployee).isLessThan(26);
    }

    @Test
    void platformAdminGetsForbiddenOnAdminDashboard() {
        Session platform = platformSession();

        ResponseEntity<JsonNode> response = dashboard(platform, "admin");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void crossTenantAdminCannotSeeAnotherTenantData() {
        Session adminA = registerAndLogin("dash-tenant-a");
        createEmployee(adminA, "dash-a-" + adminA.slug() + "@example.com", "Ann", "Alpha");
        LocalDate today = LocalDate.now();

        Session adminB = registerAndLogin("dash-tenant-b");
        String bEmployee = createEmployee(
                adminB, "dash-b-" + adminB.slug() + "@example.com", "Bob", "Beta");
        insertAttendanceStatus(POSTGRES, adminB.tenantId(), bEmployee, today, "ABSENT");

        JsonNode dashboardA = adminDashboard(adminA);
        JsonNode dashboardB = adminDashboard(adminB);

        // Each tenant sees its own administrator profile plus the created employee.
        assertThat(dashboardA.get("employees").get("totalEmployees").asLong()).isEqualTo(2);
        assertThat(dashboardB.get("employees").get("totalEmployees").asLong()).isEqualTo(2);
        assertThat(dashboardA.get("attendanceToday").get("absent").asLong()).isZero();
        assertThat(dashboardB.get("attendanceToday").get("absent").asLong()).isEqualTo(1);
        assertThat(dashboardA.get("attendanceToday").get("present").asLong()).isZero();
    }
}
