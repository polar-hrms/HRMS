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

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class DashboardPermissionIT extends DashboardITSupport {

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
    void everyEndpointRejectsCallersMissingTheRequiredAuthorities() {
        Session admin = registerAndLogin("dash-perm-roles");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-perm-mgr-" + admin.slug() + "@example.com",
                "MANAGER", "Mo", "Manager");
        Session hr = createTenantUserWithRole(
                POSTGRES, admin, "dash-perm-hr-" + admin.slug() + "@example.com",
                "HR_ADMIN", "Hana", "Hr");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "dash-perm-emp-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Eli", "Employee");
        Session noPermissions = createTenantUserWithPermissions(
                admin,
                "dash-perm-none-" + admin.slug() + "@example.com",
                List.of(),
                "Nina",
                "None");

        // Phase 16 auto-provisions the administrator's employee profile, so the
        // employee dashboard now resolves instead of returning the link hint.
        ResponseEntity<JsonNode> adminEmployeeDashboard = dashboard(admin, "employee");
        assertThat(adminEmployeeDashboard.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminEmployeeDashboard.getBody().get("profile")).isNotNull();
        // The seeded HR role holds the team read codes and has an employee row,
        // so it reaches the manager endpoint and sees an empty team.
        ResponseEntity<JsonNode> hrManager = dashboard(hr, "manager");
        assertThat(hrManager.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(hrManager.getBody().get("team").get("teamSize").asLong()).isZero();

        Session employeeReadOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-readonly-" + admin.slug() + "@example.com",
                List.of("EMPLOYEE_READ"),
                "Rhea",
                "ReadOnly");
        assertThat(dashboard(employeeReadOnly, "manager").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(admin, "platform").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(manager, "admin").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(employee, "admin").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(employee, "manager").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(noPermissions, "employee").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void attendanceOnlyAdminGetsOnlyAttendanceAndHolidaySections() {
        Session admin = registerAndLogin("dash-perm-partial");
        Session attendanceOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-att-" + admin.slug() + "@example.com",
                List.of("ATTENDANCE_READ"),
                "Att",
                "Only");
        String employeeId = createEmployee(
                admin, "dash-perm-att-emp-" + admin.slug() + "@example.com",
                "Pearl", "Present");
        insertAttendanceStamp(POSTGRES, admin.tenantId(), employeeId, LocalDate.now());
        createHoliday(admin, LocalDate.now().plusDays(2), "Partial Day");

        JsonNode dashboard = adminDashboard(attendanceOnly);

        assertThat(dashboard.get("attendanceToday")).isNotNull();
        assertThat(dashboard.get("attendanceToday").get("present").asLong()).isEqualTo(1);
        assertThat(dashboard.get("upcomingHolidays")).isNotNull();
        assertThat(dashboard.get("upcomingHolidays").size()).isEqualTo(1);
        assertThat(isJsonNull(dashboard.get("employees"))).isTrue();
        assertThat(isJsonNull(dashboard.get("setupProgress"))).isTrue();
        assertThat(dashboard.get("attendanceTrend")).isNotNull();
        assertThat(dashboard.get("attendanceTrend").size()).isEqualTo(7);
        assertThat(isJsonNull(dashboard.get("leave"))).isTrue();
        assertThat(isJsonNull(dashboard.get("leaveByType"))).isTrue();
        assertThat(isJsonNull(dashboard.get("pendingRegularizations"))).isTrue();
        assertThat(isJsonNull(dashboard.get("recentActivity"))).isTrue();
        assertThat(isJsonNull(dashboard.get("newJoinersThisMonth"))).isTrue();
        assertThat(isJsonNull(dashboard.get("employeeTrend"))).isTrue();
        assertThat(isJsonNull(dashboard.get("departmentOverview"))).isTrue();
        assertThat(isJsonNull(dashboard.get("upcomingLeaves"))).isTrue();
        // Today and timezone stay present even for a partial admin caller.
        assertThat(dashboard.get("today").asString()).isNotBlank();
        assertThat(dashboard.get("timezone").asString()).isNotBlank();
    }

    @Test
    void employeeReadOnlyAdminGetsOnlyEmployeeSections() {
        Session admin = registerAndLogin("dash-perm-employee-only");
        Session employeeOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-emp-read-" + admin.slug() + "@example.com",
                List.of("EMPLOYEE_READ"),
                "Elsa",
                "EmployeeRead");

        JsonNode dashboard = adminDashboard(employeeOnly);

        assertThat(dashboard.get("employees")).isNotNull();
        // The administrator's auto-provisioned profile plus this user's profile.
        assertThat(dashboard.get("employees").get("totalEmployees").asLong()).isEqualTo(2);
        assertThat(dashboard.get("setupProgress").get("employees").asLong()).isEqualTo(2);
        assertThat(dashboard.get("recentActivity")).isNotNull();
        assertThat(dashboard.get("newJoinersThisMonth")
                .asLong()).isGreaterThanOrEqualTo(1);
        assertThat(dashboard.get("employeeTrend")).isNotNull();
        assertThat(dashboard.get("departmentOverview")).isNotNull();
        assertThat(isJsonNull(dashboard.get("upcomingLeaves"))).isTrue();
        assertThat(isJsonNull(dashboard.get("attendanceTrend"))).isTrue();
        assertThat(isJsonNull(dashboard.get("leaveByType"))).isTrue();
        assertThat(isJsonNull(dashboard.get("attendanceToday"))).isTrue();
        assertThat(isJsonNull(dashboard.get("upcomingHolidays"))).isTrue();
        assertThat(isJsonNull(dashboard.get("leave"))).isTrue();
        assertThat(isJsonNull(dashboard.get("pendingRegularizations"))).isTrue();
    }

    @Test
    void managerApprovalSubFieldsAreIndependentNulls() {
        Session admin = registerAndLogin("dash-perm-team-null");
        // Leave-team read but no regularization read: the leave count is a
        // number, the regularization count is null, not zero (API-003).
        Session leaveTeamOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-lto-" + admin.slug() + "@example.com",
                List.of("EMPLOYEE_READ_TEAM", "LEAVE_REQUEST_READ_TEAM"),
                "Lena",
                "LeaveTeam");
        JsonNode leaveOnly = managerDashboard(leaveTeamOnly).get("pendingTeamApprovals");
        assertThat(leaveOnly.get("leaveRequests").asLong()).isZero();
        assertThat(leaveOnly.get("regularizations").isNull()).isTrue();

        Session regularizationOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-reg-" + admin.slug() + "@example.com",
                List.of("EMPLOYEE_READ_TEAM", "ATTENDANCE_REGULARIZATION_READ"),
                "Rex",
                "Regularization");
        JsonNode regularizationOnlyApprovals =
                managerDashboard(regularizationOnly).get("pendingTeamApprovals");
        assertThat(regularizationOnlyApprovals.get("leaveRequests").isNull()).isTrue();
        assertThat(regularizationOnlyApprovals.get("regularizations").asLong()).isZero();
    }

    @Test
    void roleMismatchReturns403() {
        Session admin = registerAndLogin("dash-perm-role-mismatch");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "dash-perm-mismatch-" + admin.slug() + "@example.com",
                "MANAGER", "Mia", "Manager");

        ResponseEntity<JsonNode> response = dashboard(manager, "admin");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void attendanceSelfOnlyEmployeeGetsOnlyAttendanceSections() {
        Session admin = registerAndLogin("dash-perm-self");
        Session selfOnly = createTenantUserWithPermissions(
                admin,
                "dash-perm-self-" + admin.slug() + "@example.com",
                List.of("ATTENDANCE_SELF_READ"),
                "Sam",
                "Self");

        JsonNode dashboard = employeeDashboard(selfOnly);

        assertThat(dashboard.get("todayAttendance")).isNotNull();
        assertThat(dashboard.get("monthAttendance")).isNotNull();
        assertThat(isJsonNull(dashboard.get("profile"))).isTrue();
        assertThat(isJsonNull(dashboard.get("todayShift"))).isTrue();
        assertThat(isJsonNull(dashboard.get("leaveBalances"))).isTrue();
        assertThat(isJsonNull(dashboard.get("pendingLeaveRequests"))).isTrue();
        assertThat(isJsonNull(dashboard.get("recentLeaveRequests"))).isTrue();
    }

    @Test
    void partialPermissionDashboardIsStillTenantScopedByRls() {
        Session adminA = registerAndLogin("dash-perm-tenant-a");
        Session attendanceOnly = createTenantUserWithPermissions(
                adminA,
                "dash-perm-a-" + adminA.slug() + "@example.com",
                List.of("ATTENDANCE_READ"),
                "Ava",
                "Alpha");
        String aEmployee = createEmployee(
                adminA, "dash-perm-a-emp-" + adminA.slug() + "@example.com",
                "Aria", "Present");
        insertAttendanceStamp(POSTGRES, adminA.tenantId(), aEmployee, LocalDate.now());

        Session adminB = registerAndLogin("dash-perm-tenant-b");
        String bEmployee = createEmployee(
                adminB, "dash-perm-b-emp-" + adminB.slug() + "@example.com",
                "Bory", "Absent");
        insertAttendanceStatus(
                POSTGRES, adminB.tenantId(), bEmployee, LocalDate.now(), "ABSENT");

        JsonNode dashboard = adminDashboard(attendanceOnly);

        assertThat(dashboard.get("attendanceToday").get("present").asLong()).isEqualTo(1);
        assertThat(dashboard.get("attendanceToday").get("absent").asLong()).isZero();
        assertThat(isJsonNull(dashboard.get("employees"))).isTrue();
    }
}
