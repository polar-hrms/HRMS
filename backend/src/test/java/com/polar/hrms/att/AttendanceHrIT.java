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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceHrIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void hrManualEntryCreatesRecordAndHistory() {
        Session admin = registerAndLogin("hr-entry");
        String employeeId = createEmployee(
                admin, "hr-entry-" + admin.slug() + "@example.com", "Hr", "Entry");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "PRESENT",
                        "checkInAt", today + "T09:15:00",
                        "checkOutAt", today + "T18:05:00",
                        "remarks", "Manual entry"),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode record = created.getBody();
        assertThat(record.get("status").asString()).isEqualTo("PRESENT");
        assertThat(record.get("checkInSource").asString()).isEqualTo("HR_MANUAL");
        assertThat(record.get("checkOutSource").asString()).isEqualTo("HR_MANUAL");
        assertThat(record.get("workedMinutes").asInt()).isEqualTo(530);
        assertThat(record.get("lateMinutes").asInt()).isEqualTo(5);
        assertThat(record.get("earlyDepartureMinutes").asInt()).isZero();

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + record.get("attendanceId").asString() + "/history",
                null,
                admin.token());
        assertThat(history.getBody()).hasSize(1);
        JsonNode entry = history.getBody().get(0);
        assertThat(entry.get("changeType").asString()).isEqualTo("HR_ENTRY");
        assertThat(entry.get("oldValue").isNull()).isTrue();
        assertThat(entry.get("newValue").get("attendanceStatus").asString())
                .isEqualTo("PRESENT");
    }

    @Test
    void manualEntryRejectsFutureDateAndInvalidStatusTimes() {
        Session admin = registerAndLogin("hr-validation");
        String employeeId = createEmployee(
                admin, "hr-validation-" + admin.slug() + "@example.com", "Hr", "Validation");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> future = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.plusDays(1).toString(),
                        "status", "PRESENT",
                        "checkInAt", today + "T09:00:00"),
                admin.token());
        assertThat(future.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(future.getBody().get("code").asString()).isEqualTo("ATTENDANCE_FUTURE_DATE");

        ResponseEntity<JsonNode> absentWithTimes = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT",
                        "checkInAt", today + "T09:00:00"),
                admin.token());
        assertThat(absentWithTimes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(absentWithTimes.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> presentWithoutCheckIn = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "PRESENT"),
                admin.token());
        assertThat(presentWithoutCheckIn.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> manualNotMarked = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "NOT_MARKED"),
                admin.token());
        assertThat(manualNotMarked.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void manualEntryRejectsDuplicateDay() {
        Session admin = registerAndLogin("hr-dup");
        String employeeId = createEmployee(
                admin, "hr-dup-" + admin.slug() + "@example.com", "Hr", "Duplicate");
        LocalDate today = LocalDate.now();
        Map<String, Object> body = Map.of(
                "employeeId", employeeId,
                "attendanceDate", today.toString(),
                "status", "ABSENT");

        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance", body, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/attendance", body, admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_ALREADY_EXISTS");
    }

    @Test
    void correctionRequiresReasonAndWritesDiffHistory() {
        Session admin = registerAndLogin("hr-correction");
        String employeeId = createEmployee(
                admin, "hr-correction-" + admin.slug() + "@example.com", "Hr", "Correction");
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

        Map<String, Object> correction = new HashMap<>();
        correction.put("status", "HALF_DAY");
        correction.put("checkInAt", today + "T09:00:00");
        correction.put("checkOutAt", today + "T13:00:00");
        correction.put("remarks", "Corrected to half day");

        ResponseEntity<JsonNode> missingReason = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/" + created.get("attendanceId").asString(),
                correction,
                admin.token());
        assertThat(missingReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        correction.put("changeReason", "Employee left early");
        ResponseEntity<JsonNode> corrected = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/" + created.get("attendanceId").asString(),
                correction,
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
        JsonNode correctionEntry = history.getBody().get(1);
        assertThat(correctionEntry.get("changeType").asString()).isEqualTo("HR_CORRECTION");
        assertThat(correctionEntry.get("changeReason").asString())
                .isEqualTo("Employee left early");
        assertThat(correctionEntry.get("oldValue").get("attendanceStatus").asString())
                .isEqualTo("PRESENT");
        assertThat(correctionEntry.get("newValue").get("attendanceStatus").asString())
                .isEqualTo("HALF_DAY");
    }

    @Test
    void employeeCannotUseHrEntryOrCorrectionEndpoints() {
        Session admin = registerAndLogin("hr-employee-denied");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "hr-employee-denied-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Denied", "Employee");
        String otherEmployeeId = createEmployee(
                admin, "hr-other-" + admin.slug() + "@example.com", "Other", "Employee");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> create = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", otherEmployeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                employee.token());
        assertThat(create.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        JsonNode record = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", otherEmployeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token()).getBody();
        ResponseEntity<JsonNode> correct = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/" + record.get("attendanceId").asString(),
                Map.of(
                        "status", "PRESENT",
                        "checkInAt", today + "T09:00:00",
                        "changeReason", "Unauthorized correction"),
                employee.token());
        assertThat(correct.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void attendanceListFiltersAndHonoursManagerTeamScope() {
        Session admin = registerAndLogin("hr-list");
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, "manager-" + admin.slug() + "@example.com",
                "MANAGER", "Team", "Manager");
        String managerEmployeeId = findEmployeeId(admin, manager.email());

        Map<String, Object> reportBody = new HashMap<>();
        reportBody.put("firstName", "Direct");
        reportBody.put("lastName", "Report");
        reportBody.put("officialEmail", "report-" + admin.slug() + "@example.com");
        reportBody.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        reportBody.put("reportingManagerId", managerEmployeeId);
        ResponseEntity<JsonNode> reportCreated = exchange(
                HttpMethod.POST, "/api/v1/employees", reportBody, admin.token());
        assertThat(reportCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String reportEmployeeId = reportCreated.getBody().get("employeeId").asString();
        String unrelatedEmployeeId = createEmployee(
                admin, "unrelated-" + admin.slug() + "@example.com", "Unrelated", "Employee");

        LocalDate today = LocalDate.now();
        JsonNode reportRecord = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", reportEmployeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token()).getBody();
        JsonNode unrelatedRecord = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", unrelatedEmployeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token()).getBody();

        ResponseEntity<JsonNode> managerList = exchange(
                HttpMethod.GET, "/api/v1/attendance", null, manager.token());
        assertThat(managerList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(managerList.getBody().get("content")).hasSize(1);
        assertThat(managerList.getBody().get("content").get(0).get("employeeId").asString())
                .isEqualTo(reportEmployeeId);

        ResponseEntity<JsonNode> managerSeesReport = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + reportRecord.get("attendanceId").asString(),
                null,
                manager.token());
        assertThat(managerSeesReport.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> managerDenied = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + unrelatedRecord.get("attendanceId").asString(),
                null,
                manager.token());
        assertThat(managerDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> filtered = exchange(
                HttpMethod.GET,
                "/api/v1/attendance?employeeId=" + unrelatedEmployeeId + "&status=ABSENT",
                null,
                admin.token());
        assertThat(filtered.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filtered.getBody().get("content")).hasSize(1);
    }

    @Test
    void attendanceListRejectsInvalidFilterAndRange() {
        Session admin = registerAndLogin("hr-list-validation");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> invalidStatus = exchange(
                HttpMethod.GET, "/api/v1/attendance?status=NOPE", null, admin.token());
        assertThat(invalidStatus.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> reversed = exchange(
                HttpMethod.GET,
                "/api/v1/attendance?from=" + today + "&to=" + today.minusDays(1),
                null,
                admin.token());
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void holidayCrudEnforcesUniqueScope() {
        Session admin = registerAndLogin("hr-holiday");
        LocalDate date = LocalDate.now().plusDays(10);

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/holidays",
                Map.of(
                        "holidayDate", date.toString(),
                        "holidayName", "Founders Day",
                        "description", "Tenant-wide holiday"),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String holidayId = created.getBody().get("holidayId").asString();

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/holidays",
                Map.of(
                        "holidayDate", date.toString(),
                        "holidayName", "Duplicate"),
                admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_HOLIDAY_DUPLICATE");

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/holidays/" + holidayId,
                Map.of(
                        "holidayDate", date.plusDays(1).toString(),
                        "holidayName", "Moved Founders Day"),
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("holidayDate").asString())
                .isEqualTo(date.plusDays(1).toString());

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/holidays?from=" + date + "&to=" + date.plusDays(2),
                null,
                admin.token());
        assertThat(list.getBody()).hasSize(1);

        assertThat(exchange(
                HttpMethod.DELETE,
                "/api/v1/attendance/holidays/" + holidayId,
                null,
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> empty = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/holidays?from=" + date + "&to=" + date.plusDays(2),
                null,
                admin.token());
        assertThat(empty.getBody()).isEmpty();
    }

    @Test
    void policyUpdatePersistsAndValidatesThresholds() {
        Session admin = registerAndLogin("hr-policy");
        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET, "/api/v1/attendance/policies/current", null, admin.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody().get("policyName").asString())
                .isEqualTo("Default Attendance Policy");

        Map<String, Object> update = new HashMap<>();
        update.put("policyName", "Custom Policy");
        update.put("standardStartTime", "08:30:00");
        update.put("standardEndTime", "17:30:00");
        update.put("gracePeriodMinutes", 15);
        update.put("earlyDepartureGraceMinutes", 5);
        update.put("halfDayMinimumMinutes", 180);
        update.put("fullDayMinimumMinutes", 420);
        update.put("weeklyOffDays", java.util.List.of(6, 7));
        update.put("maxRegularizationDaysBack", 45);
        update.put("description", "Updated by test");

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT, "/api/v1/attendance/policies/current", update, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("policyName").asString()).isEqualTo("Custom Policy");
        assertThat(updated.getBody().get("weeklyOffDays")).hasSize(2);

        update.put("fullDayMinimumMinutes", 60);
        ResponseEntity<JsonNode> invalid = exchange(
                HttpMethod.PUT, "/api/v1/attendance/policies/current", update, admin.token());
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void employeeCanReadPolicyButNotChangeIt() {
        Session admin = registerAndLogin("hr-policy-perm");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "hr-policy-perm-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Policy", "Reader");

        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET, "/api/v1/attendance/policies/current", null, employee.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> update = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/policies/current",
                Map.of(
                        "policyName", "Employee Policy",
                        "standardStartTime", "09:00:00",
                        "standardEndTime", "18:00:00",
                        "gracePeriodMinutes", 10,
                        "earlyDepartureGraceMinutes", 0,
                        "halfDayMinimumMinutes", 240,
                        "fullDayMinimumMinutes", 480,
                        "weeklyOffDays", java.util.List.of(6, 7),
                        "maxRegularizationDaysBack", 30),
                employee.token());
        assertThat(update.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void periodLockLifecycleRetainsReopenedEpisode() {
        Session admin = registerAndLogin("hr-lock");
        LocalDate today = LocalDate.now();
        Map<String, Object> body =
                Map.of("year", today.getYear(), "month", today.getMonthValue());

        ResponseEntity<JsonNode> locked = exchange(
                HttpMethod.POST, "/api/v1/attendance/period-locks", body, admin.token());
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(locked.getBody().get("locked").asBoolean()).isTrue();
        String lockId = locked.getBody().get("periodLockId").asString();

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/attendance/period-locks", body, admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_ALREADY_LOCKED");

        ResponseEntity<JsonNode> reopened = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks/" + lockId + "/reopen",
                null,
                admin.token());
        assertThat(reopened.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reopened.getBody().get("locked").asBoolean()).isFalse();

        ResponseEntity<JsonNode> reopenAgain = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/period-locks/" + lockId + "/reopen",
                null,
                admin.token());
        assertThat(reopenAgain.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/period-locks?year=" + today.getYear(),
                null,
                admin.token());
        assertThat(list.getBody()).hasSize(1);
        assertThat(list.getBody().get(0).get("reopenedAt").isNull()).isFalse();
    }

    @Test
    void summaryAggregatesStatusCountsAndWorkedMinutes() {
        Session admin = registerAndLogin("hr-summary-aggregate");
        String employeeId = createEmployee(
                admin, "hr-summary-aggregate-" + admin.slug() + "@example.com",
                "Hr", "Aggregate");
        LocalDate today = LocalDate.now();

        createRecord(admin, employeeId, today, "PRESENT",
                today + "T09:00:00", today + "T18:00:00");
        createRecord(admin, employeeId, today.minusDays(1), "ABSENT", null, null);
        createRecord(admin, employeeId, today.minusDays(2), "HALF_DAY",
                today.minusDays(2) + "T09:00:00", today.minusDays(2) + "T13:00:00");
        createRecord(admin, employeeId, today.minusDays(3), "WEEKLY_OFF", null, null);
        createRecord(admin, employeeId, today.minusDays(4), "HOLIDAY", null, null);
        createRecord(admin, employeeId, today.minusDays(5), "ON_LEAVE", null, null);
        createRecord(admin, employeeId, today.minusDays(6), "WORK_FROM_HOME",
                today.minusDays(6) + "T09:00:00", today.minusDays(6) + "T18:00:00");

        ResponseEntity<JsonNode> summary = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + employeeId
                        + "&from=" + today.minusDays(6) + "&to=" + today,
                null,
                admin.token());
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = summary.getBody();
        assertThat(body.get("totalDays").asInt()).isEqualTo(7);
        assertThat(body.get("presentDays").asInt()).isEqualTo(1);
        assertThat(body.get("workFromHomeDays").asInt()).isEqualTo(1);
        assertThat(body.get("halfDays").asInt()).isEqualTo(1);
        assertThat(body.get("absentDays").asInt()).isEqualTo(1);
        // The summary unions explicit records with the policy's weekly-off
        // calendar, so weekend days inside the range also count.
        assertThat(body.get("weeklyOffDays").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(body.get("holidayDays").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(body.get("onLeaveDays").asInt()).isEqualTo(1);
        assertThat(body.get("notMarkedDays").asInt()).isZero();
        assertThat(body.get("totalWorkedMinutes").asLong()).isEqualTo(1320);
    }

    @Test
    void manualEntrySupportsLeaveAndWeeklyOffWithoutTimes() {
        Session admin = registerAndLogin("hr-non-presence");
        String employeeId = createEmployee(
                admin, "hr-non-presence-" + admin.slug() + "@example.com",
                "Non", "Presence");
        LocalDate today = LocalDate.now();

        ResponseEntity<JsonNode> leave = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "ON_LEAVE",
                        "remarks", "Approved leave recorded manually"),
                admin.token());
        assertThat(leave.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(leave.getBody().get("status").asString()).isEqualTo("ON_LEAVE");
        assertThat(leave.getBody().get("checkInAt").isNull()).isTrue();

        ResponseEntity<JsonNode> weeklyOff = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.minusDays(1).toString(),
                        "status", "WEEKLY_OFF"),
                admin.token());
        assertThat(weeklyOff.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> leaveWithTimes = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.minusDays(2).toString(),
                        "status", "ON_LEAVE",
                        "checkInAt", today.minusDays(2) + "T09:00:00"),
                admin.token());
        assertThat(leaveWithTimes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void correctionCanMoveAbsentToPresentAndKeepsOldSnapshot() {
        Session admin = registerAndLogin("hr-absent-fix");
        String employeeId = createEmployee(
                admin, "hr-absent-fix-" + admin.slug() + "@example.com", "Absent", "Fix");
        LocalDate today = LocalDate.now();
        JsonNode created = exchange(
                HttpMethod.POST,
                "/api/v1/attendance",
                Map.of(
                        "employeeId", employeeId,
                        "attendanceDate", today.toString(),
                        "status", "ABSENT"),
                admin.token()).getBody();

        ResponseEntity<JsonNode> corrected = exchange(
                HttpMethod.PUT,
                "/api/v1/attendance/" + created.get("attendanceId").asString(),
                Map.of(
                        "status", "PRESENT",
                        "checkInAt", today + "T09:00:00",
                        "checkOutAt", today + "T18:00:00",
                        "remarks", "Employee was present",
                        "changeReason", "Badge reader failure"),
                admin.token());
        assertThat(corrected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(corrected.getBody().get("status").asString()).isEqualTo("PRESENT");
        assertThat(corrected.getBody().get("workedMinutes").asInt()).isEqualTo(540);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/" + created.get("attendanceId").asString() + "/history",
                null,
                admin.token());
        JsonNode latest = history.getBody().get(1);
        assertThat(latest.get("changeType").asString()).isEqualTo("HR_CORRECTION");
        assertThat(latest.get("oldValue").get("attendanceStatus").asString()).isEqualTo("ABSENT");
        assertThat(latest.get("oldValue").get("checkInAt").isNull()).isTrue();
        assertThat(latest.get("newValue").get("attendanceStatus").asString()).isEqualTo("PRESENT");
        assertThat(latest.get("newValue").get("checkInAt").isNull()).isFalse();
    }

    @Test
    void companySummaryExpectedDaysUseWorkingDaysJoiningDatesAndHolidays() {
        Session admin = registerAndLogin("hr-company-summary");
        String firstEmail = "full-month-" + admin.slug() + "@example.com";
        String firstEmployeeId = createEmployeeWithJoining(
                admin, firstEmail, "Full", "Month", "2020-01-01");
        LocalDate monthStart = LocalDate.now().withDayOfMonth(1).minusMonths(1);
        LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
        LocalDate lateJoinerJoin = monthStart.plusDays(14);
        createEmployeeWithJoining(
                admin, "late-joiner-" + admin.slug() + "@example.com",
                "Late", "Joiner", lateJoinerJoin.toString());

        java.util.List<LocalDate> workingDays = new java.util.ArrayList<>();
        for (LocalDate date = monthStart; !date.isAfter(monthEnd); date = date.plusDays(1)) {
            if (date.getDayOfWeek() != java.time.DayOfWeek.SATURDAY
                    && date.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
                workingDays.add(date);
            }
        }
        int present = 0;
        int wfh = 0;
        int half = 0;
        int absent = 0;
        int onLeave = 0;
        int marked = 0;
        for (int i = 0; i < workingDays.size(); i++) {
            LocalDate date = workingDays.get(i);
            if (i < 5) {
                createRecord(admin, firstEmployeeId, date, "PRESENT",
                        date + "T09:00:00", date + "T18:00:00");
                present++;
                marked++;
            } else if (i < 8) {
                createRecord(admin, firstEmployeeId, date, "WORK_FROM_HOME",
                        date + "T09:00:00", date + "T18:00:00");
                wfh++;
                marked++;
            } else if (i < 10) {
                createRecord(admin, firstEmployeeId, date, "HALF_DAY",
                        date + "T09:00:00", date + "T13:00:00");
                half++;
                marked++;
            } else if (i < 12) {
                createRecord(admin, firstEmployeeId, date, "ABSENT", null, null);
                absent++;
                marked++;
            } else if (i < 14) {
                createRecord(admin, firstEmployeeId, date, "ON_LEAVE", null, null);
                onLeave++;
                marked++;
            }
        }
        int lateJoinerExpected = 0;
        for (LocalDate date = lateJoinerJoin; !date.isAfter(monthEnd); date = date.plusDays(1)) {
            if (date.getDayOfWeek() != java.time.DayOfWeek.SATURDAY
                    && date.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
                lateJoinerExpected++;
            }
        }
        long expected = workingDays.size() + lateJoinerExpected;

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary/company?from=" + monthStart + "&to=" + monthEnd,
                null,
                admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = response.getBody();
        assertThat(body.get("present").asInt()).isEqualTo(present);
        assertThat(body.get("workFromHome").asInt()).isEqualTo(wfh);
        assertThat(body.get("halfDay").asInt()).isEqualTo(half);
        assertThat(body.get("absent").asInt()).isEqualTo(absent);
        assertThat(body.get("onLeave").asInt()).isEqualTo(onLeave);
        assertThat(body.get("totalRecords").asInt()).isEqualTo(marked);
        long notMarked = body.get("notMarked").asLong();
        assertThat(notMarked).isEqualTo(expected - marked);
        assertThat((long) body.get("present").asInt()
                + body.get("workFromHome").asInt()
                + body.get("halfDay").asInt()
                + body.get("absent").asInt()
                + body.get("onLeave").asInt()
                + notMarked).isEqualTo(expected);
    }

    private String createEmployeeWithJoining(
            Session admin, String email, String firstName, String lastName, String joining) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("officialEmail", email);
        body.put("dateOfJoining", joining);
        body.put("contactNumber", "+91 90000 00000");
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    private JsonNode createRecord(
            Session admin,
            String employeeId,
            LocalDate date,
            String status,
            String checkInAt,
            String checkOutAt) {
        Map<String, Object> body = new HashMap<>();
        body.put("employeeId", employeeId);
        body.put("attendanceDate", date.toString());
        body.put("status", status);
        if (checkInAt != null) {
            body.put("checkInAt", checkInAt);
        }
        if (checkOutAt != null) {
            body.put("checkOutAt", checkOutAt);
        }
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST, "/api/v1/attendance", body, admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    @Test
    void summaryRejectsReversedRange() {
        Session admin = registerAndLogin("hr-summary");
        String employeeId = createEmployee(
                admin, "hr-summary-" + admin.slug() + "@example.com", "Hr", "Summary");
        LocalDate today = LocalDate.now();
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + employeeId
                        + "&from=" + today + "&to=" + today.minusDays(2),
                null,
                admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void summaryRejectsASpanLongerThan366Days() {
        Session admin = registerAndLogin("hr-summary-span");
        String employeeId = createEmployee(
                admin, "hr-summary-span-" + admin.slug() + "@example.com", "Hr", "Span");
        // No `to` supplied: the summary would otherwise default to today and
        // aggregate 26 years day by day.
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + employeeId + "&from=2000-01-01",
                null,
                admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_RANGE_TOO_LARGE");
    }
}
