package com.polar.hrms.dashboard;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ManagerDashboardIT extends DashboardITSupport {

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
    void teamSizeCountsDirectAndIndirectReports() {
        Team team = setupTeam("dash-manager-size");

        JsonNode dashboard = managerDashboard(team.manager());

        assertThat(dashboard.get("today").asString()).isEqualTo(LocalDate.now().toString());
        assertThat(dashboard.get("team").get("teamSize").asLong()).isEqualTo(5);
        assertThat(dashboard.get("team").get("directReports").asLong()).isEqualTo(3);
    }

    @Test
    void teamAttendanceTodayMatchesReportRecords() {
        Team team = setupTeam("dash-manager-attendance");
        LocalDate today = LocalDate.now();
        insertAttendanceStamp(POSTGRES, team.admin().tenantId(), team.direct1Id(), today);
        insertAttendanceStatus(POSTGRES, team.admin().tenantId(), team.direct2Id(), today, "ABSENT");
        insertAttendanceStatus(POSTGRES, team.admin().tenantId(), team.direct3Id(), today, "ON_LEAVE");
        insertAttendanceStatus(POSTGRES, team.admin().tenantId(), team.indirect1Id(), today, "NOT_MARKED");
        insertAttendanceStatus(POSTGRES, team.admin().tenantId(), team.indirect2Id(), today, "WEEKLY_OFF");

        JsonNode attendance = managerDashboard(team.manager()).get("teamAttendanceToday");

        assertThat(attendance.get("date").asString()).isEqualTo(today.toString());
        assertThat(attendance.get("present").asLong()).isEqualTo(1);
        assertThat(attendance.get("absent").asLong()).isEqualTo(1);
        assertThat(attendance.get("onLeave").asLong()).isEqualTo(1);
        assertThat(attendance.get("notMarked").asLong()).isEqualTo(1);
    }

    @Test
    void pendingApprovalsCountOnlyReports() {
        Team team = setupTeam("dash-manager-pending");
        JsonNode type = createLeaveType(team.admin(), "CL", "Casual Leave", true);
        createLeavePolicy(team.admin(), type.get("leaveTypeId").asString(),
                new BigDecimal("12.00"), true, null, null);

        ResponseEntity<JsonNode> reportLeave = applyLeave(
                team.direct1(), type.get("leaveTypeId").asString(),
                nextWorkingDay(), nextWorkingDay(), false, null, "Report leave");
        assertThat(reportLeave.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Session outsider = createTenantUserWithRole(
                POSTGRES, team.admin(),
                "dash-outsider-" + team.admin().slug() + "@example.com",
                "EMPLOYEE", "Olive", "Outsider");
        ResponseEntity<JsonNode> outsiderLeave = applyLeave(
                outsider, type.get("leaveTypeId").asString(),
                nextWorkingDay(), nextWorkingDay(), false, null, "Other team leave");
        assertThat(outsiderLeave.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        insertRegularization(team.admin(), team.direct1Id(), LocalDate.now());

        JsonNode approvals = managerDashboard(team.manager()).get("pendingTeamApprovals");

        assertThat(approvals.get("leaveRequests").asLong()).isEqualTo(1);
        assertThat(approvals.get("regularizations").asLong()).isEqualTo(1);

        // WF-DASH-002: after the manager approves, the request waits at the HR
        // stage and must no longer count as the manager's pending approval.
        assertThat(approveLeave(team.manager(), requestId(reportLeave), "Manager ok")
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode afterManager = managerDashboard(team.manager()).get("pendingTeamApprovals");
        assertThat(afterManager.get("leaveRequests").asLong()).isZero();
    }

    @Test
    void teamLeaveCalendarShowsOnlyApprovedReportLeave() {
        Team team = setupTeam("dash-manager-calendar");
        JsonNode type = createLeaveType(team.admin(), "CL", "Casual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();
        createLeavePolicy(team.admin(), leaveTypeId,
                new BigDecimal("12.00"), true, null, null);

        LocalDate reportDay = nextWorkingDay();
        ResponseEntity<JsonNode> reportLeave = applyLeave(
                team.direct1(), leaveTypeId, reportDay, reportDay,
                false, null, "Team calendar leave");
        assertThat(reportLeave.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(approveLeave(team.manager(), requestId(reportLeave), "Approved")
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        Session outsider = createTenantUserWithRole(
                POSTGRES, team.admin(),
                "dash-cal-outsider-" + team.admin().slug() + "@example.com",
                "EMPLOYEE", "Otto", "Outsider");
        LocalDate outsiderDay = nextWorkingDay().plusWeeks(1);
        ResponseEntity<JsonNode> outsiderLeave = applyLeave(
                outsider, leaveTypeId, outsiderDay, outsiderDay,
                false, null, "Other team calendar leave");
        assertThat(approveLeave(team.admin(), requestId(outsiderLeave), "Approved")
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode calendar = managerDashboard(team.manager()).get("teamLeaveCalendar");

        assertThat(calendar.size()).isEqualTo(1);
        JsonNode entry = calendar.get(0);
        assertThat(entry.get("employeeId").asString()).isEqualTo(team.direct1Id());
        assertThat(entry.get("leaveTypeCode").asString()).isEqualTo("CL");
        assertThat(entry.get("startDate").asString()).isEqualTo(reportDay.toString());
    }

    @Test
    void presentAndHalfDayAreSeparate() {
        Team team = setupTeam("dash-manager-split");
        LocalDate today = LocalDate.now();
        insertAttendanceStamp(POSTGRES, team.admin().tenantId(), team.direct1Id(), today);
        insertAttendancePresence(
                POSTGRES, team.admin().tenantId(), team.direct2Id(), today, "WORK_FROM_HOME");
        insertAttendancePresence(
                POSTGRES, team.admin().tenantId(), team.direct3Id(), today, "HALF_DAY");
        insertAttendanceStatus(
                POSTGRES, team.admin().tenantId(), team.indirect1Id(), today, "WEEKLY_OFF");
        insertAttendanceStatus(
                POSTGRES, team.admin().tenantId(), team.indirect2Id(), today, "HOLIDAY");

        JsonNode teamAttendance = managerDashboard(team.manager()).get("teamAttendanceToday");
        assertThat(teamAttendance.get("present").asLong()).isEqualTo(2);
        assertThat(teamAttendance.get("workFromHome").asLong()).isEqualTo(1);
        assertThat(teamAttendance.get("halfDays").asLong()).isEqualTo(1);
        assertThat(teamAttendance.get("weeklyOff").asLong()).isEqualTo(1);
        assertThat(teamAttendance.get("holiday").asLong()).isEqualTo(1);
        assertThat(teamAttendance.get("absent").asLong()).isZero();

        // The tenant admin sees the same split for the same roster.
        JsonNode adminAttendance = adminDashboard(team.admin()).get("attendanceToday");
        assertThat(adminAttendance.get("present").asLong())
                .isEqualTo(teamAttendance.get("present").asLong());
        assertThat(adminAttendance.get("workFromHome").asLong())
                .isEqualTo(teamAttendance.get("workFromHome").asLong());
        assertThat(adminAttendance.get("halfDays").asLong())
                .isEqualTo(teamAttendance.get("halfDays").asLong());
    }

    @Test
    void managerDashboardUsesConstantQueries() {
        Session admin = registerAndLogin("dash-manager-queries");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-query-mgr-" + admin.slug() + "@example.com",
                "MANAGER", "Mona", "Manager");
        String managerId = findEmployeeId(admin, manager.email());
        for (int index = 0; index < 3; index++) {
            createEmployeeReportingTo(
                    admin, managerId,
                    "dash-query-r" + index + "-" + admin.slug() + "@example.com",
                    "Rep", "Employee" + index);
        }
        long withThreeReports = dashboardQueryCount(manager, "manager");

        for (int index = 3; index < 15; index++) {
            createEmployeeReportingTo(
                    admin, managerId,
                    "dash-query-r" + index + "-" + admin.slug() + "@example.com",
                    "Rep", "Employee" + index);
        }
        long withFifteenReports = dashboardQueryCount(manager, "manager");

        assertThat(withFifteenReports).isEqualTo(withThreeReports);
        assertThat(withThreeReports).isLessThan(15);
    }

    @Test
    void managerWithoutReportsGetsEmptyButValidData() {
        Session admin = registerAndLogin("dash-manager-empty");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-mgr-empty-" + admin.slug() + "@example.com",
                "MANAGER", "Mona", "Manager");

        JsonNode dashboard = managerDashboard(manager);

        // DASH-007: the tenant-local date is present even with an empty scope.
        assertThat(dashboard.get("today").asString()).isEqualTo(LocalDate.now().toString());
        assertThat(dashboard.get("team").get("teamSize").asLong()).isZero();
        assertThat(dashboard.get("team").get("directReports").asLong()).isZero();
        assertThat(dashboard.get("teamAttendanceToday").get("present").asLong()).isZero();
        assertThat(dashboard.get("pendingTeamApprovals").get("leaveRequests").asLong()).isZero();
        assertThat(dashboard.get("teamLeaveCalendar")).isEmpty();
    }

    @Test
    void managerChainIsRecursiveAndCapped() {
        Session admin = registerAndLogin("dash-manager-chain");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-chain-mgr-" + admin.slug() + "@example.com",
                "MANAGER", "Chain", "Manager");
        String managerId = findEmployeeId(admin, manager.email());
        String currentManagerId = managerId;
        List<String> chain = new ArrayList<>();
        for (int depth = 0; depth < 3; depth++) {
            String email = "dash-chain-" + depth + "-" + admin.slug() + "@example.com";
            String employeeId = createEmployeeReportingTo(
                    admin, currentManagerId, email, "Level", "Depth" + depth);
            chain.add(employeeId);
            currentManagerId = employeeId;
        }

        JsonNode dashboard = managerDashboard(manager);

        assertThat(dashboard.get("team").get("teamSize").asLong()).isEqualTo(3);
        assertThat(dashboard.get("team").get("directReports").asLong()).isEqualTo(1);
    }

    private Team setupTeam(String prefix) {
        Session admin = registerAndLogin(prefix);
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-mgr-" + admin.slug() + "@example.com",
                "MANAGER", "Mona", "Manager");
        String managerId = findEmployeeId(admin, manager.email());

        Session direct1 = createTenantUserWithRole(
                POSTGRES, admin, "dash-d1-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Dana", "One", managerId);
        Session direct2 = createTenantUserWithRole(
                POSTGRES, admin, "dash-d2-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Drew", "Two", managerId);
        Session direct3 = createTenantUserWithRole(
                POSTGRES, admin, "dash-d3-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Dora", "Three", managerId);
        String direct1Id = findEmployeeId(admin, direct1.email());
        String direct2Id = findEmployeeId(admin, direct2.email());
        String direct3Id = findEmployeeId(admin, direct3.email());

        Session indirect1 = createTenantUserWithRole(
                POSTGRES, admin, "dash-i1-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Ivan", "One", direct1Id);
        Session indirect2 = createTenantUserWithRole(
                POSTGRES, admin, "dash-i2-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Iris", "Two", direct2Id);
        String indirect1Id = findEmployeeId(admin, indirect1.email());
        String indirect2Id = findEmployeeId(admin, indirect2.email());

        return new Team(
                admin, manager, managerId,
                direct1, direct2, direct3, indirect1, indirect2,
                direct1Id, direct2Id, direct3Id, indirect1Id, indirect2Id);
    }

    private record Team(
            Session admin,
            Session manager,
            String managerId,
            Session direct1,
            Session direct2,
            Session direct3,
            Session indirect1,
            Session indirect2,
            String direct1Id,
            String direct2Id,
            String direct3Id,
            String indirect1Id,
            String indirect2Id) {
    }
}
