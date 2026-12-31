package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class Phase13OvertimeIT extends AttendanceITSupport {

    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17")
                    .withDatabaseName("phase13_overtime")
                    .withUsername("postgres")
                    .withPassword("postgres");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void holidayOvertimeIsCalculatedAndCompOffCreditedOnce() {
        Session admin = registerAndLogin("ot");
        String email = "ot-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Oscar", "Overtime");
        configureOvertimePolicy(admin);
        enableCompOff(admin);
        String compOffTypeId = createCompensatoryType(admin);
        ResponseEntity<JsonNode> compOffPolicy = exchange(
                HttpMethod.POST, "/api/v1/leave/policies",
                leavePolicyBody(compOffTypeId), admin.token());
        assertThat(compOffPolicy.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        LocalDate workDate = LocalDate.now(TENANT_ZONE).minusDays(1);
        createHoliday(admin, workDate);
        insertCompletedAttendance(
                admin.tenantId(), employeeId, workDate, 9, 0, 18, 0, 630);

        ResponseEntity<JsonNode> run = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/OVERTIME_CALCULATION/run",
                null,
                admin.token());
        assertThat(run.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(run.getBody().get("status").asString()).isEqualTo("COMPLETED");

        ResponseEntity<JsonNode> entries = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/overtime?employeeId=" + employeeId
                        + "&from=" + workDate + "&to=" + workDate,
                null,
                admin.token());
        assertThat(entries.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(entries.getBody()).hasSize(1);
        JsonNode entry = entries.getBody().get(0);
        assertThat(entry.get("otType").asString()).isEqualTo("HOLIDAY");
        assertThat(entry.get("otMinutes").asInt()).isEqualTo(150);
        assertThat(entry.get("approvalStatus").asString()).isEqualTo("PENDING");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Long accruals = owner.queryForObject("""
                SELECT count(*) FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND entry_type = 'ACCRUAL'
                  AND amount_days = 1.00
                """, Long.class,
                admin.tenantId(), employeeId, compOffTypeId);
        assertThat(accruals).isEqualTo(1L);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/"
                        + entry.get("overtimeEntryId").asString() + "/approve",
                Map.of("remarks", "Approved"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("approvalStatus").asString())
                .isEqualTo("APPROVED");
    }

    @Test
    void anotherTenantCannotReviewOvertimeOrReadAWorkflow() {
        Session first = registerAndLogin("ota");
        String email = "ota-" + first.slug() + "@example.com";
        String employeeId = createEmployee(first, email, "Olive", "Alpha");
        String policyId = configureOvertimePolicy(first);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        java.util.UUID entryId = java.util.UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_att.att_overtime_entries
                    (overtime_entry_id, tenant_id, employee_id, attendance_date,
                     overtime_policy_id, ot_minutes, ot_type, multiplier,
                     approval_status, created_by, updated_by)
                VALUES (?, ?, ?::uuid, ?, ?::uuid, 60, 'WEEKDAY', 1.50,
                        'PENDING', ?, ?)
                """,
                entryId, first.tenantId(), employeeId,
                LocalDate.now(TENANT_ZONE).minusDays(2),
                policyId, SYSTEM_ACTOR, SYSTEM_ACTOR);

        String leaveTypeId = createCompensatoryType(first);
        ResponseEntity<JsonNode> policy = exchange(
                HttpMethod.POST, "/api/v1/leave/policies",
                leavePolicyBody(leaveTypeId), first.token());
        assertThat(policy.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String leavePolicyId = policy.getBody().get("leavePolicyId").asString();

        Session second = registerAndLogin("otb");
        ResponseEntity<JsonNode> overtimeReview = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + entryId + "/approve",
                Map.of(),
                second.token());
        assertThat(overtimeReview.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> workflow = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies/" + leavePolicyId + "/workflow",
                null,
                second.token());
        assertThat(workflow.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void overtimeReviewBlocksSelfAndScopesManagerToReports() {
        Session admin = registerAndLogin("otg");
        String policyId = configureOvertimePolicy(admin);
        String adminEmployeeId = findEmployeeId(admin, admin.email());
        String managerEmail = "manager-" + admin.slug() + "@example.com";
        Session manager = createTenantUserWithRole(
                POSTGRES, admin, managerEmail, "MANAGER", "Mia", "Manager",
                adminEmployeeId);
        String managerEmployeeId = findEmployeeId(admin, managerEmail);
        String reportEmail = "report-" + admin.slug() + "@example.com";
        String reportEmployeeId = createEmployeeReportingTo(
                admin, managerEmployeeId, reportEmail, "Ravi", "Report");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        java.util.UUID managerEntryId = insertPendingOvertime(
                owner, admin.tenantId(), managerEmployeeId, policyId);
        java.util.UUID reportEntryId = insertPendingOvertime(
                owner, admin.tenantId(), reportEmployeeId, policyId);

        ResponseEntity<JsonNode> selfReview = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + managerEntryId + "/approve",
                Map.of(), manager.token());
        assertThat(selfReview.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfReview.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_SELF_REVIEW_FORBIDDEN");

        ResponseEntity<JsonNode> reportReview = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + reportEntryId + "/approve",
                Map.of("remarks", "Approved"), manager.token());
        assertThat(reportReview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reportReview.getBody().get("approvalStatus").asString())
                .isEqualTo("APPROVED");

        // HR/Tenant Admin also cannot approve their own overtime entry.
        java.util.UUID adminEntryId = insertPendingOvertime(
                owner, admin.tenantId(), adminEmployeeId, policyId);
        ResponseEntity<JsonNode> adminSelfReview = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + adminEntryId + "/approve",
                Map.of(), admin.token());
        assertThat(adminSelfReview.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(adminSelfReview.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_SELF_REVIEW_FORBIDDEN");
    }

    private java.util.UUID insertPendingOvertime(
            JdbcTemplate owner, java.util.UUID tenantId,
            String employeeId, String policyId) {
        java.util.UUID entryId = java.util.UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_att.att_overtime_entries
                    (overtime_entry_id, tenant_id, employee_id, attendance_date,
                     overtime_policy_id, ot_minutes, ot_type, multiplier,
                     approval_status, created_by, updated_by)
                VALUES (?, ?, ?::uuid, ?, ?::uuid, 60, 'WEEKDAY', 1.50,
                        'PENDING', ?, ?)
                """,
                entryId, tenantId, employeeId,
                LocalDate.now(TENANT_ZONE).minusDays(2),
                policyId, SYSTEM_ACTOR, SYSTEM_ACTOR);
        return entryId;
    }

    private String configureOvertimePolicy(Session admin) {
        Map<String, Object> body = new HashMap<>();
        body.put("policyName", "Standard Overtime");
        body.put("dailyCapMinutes", 180);
        body.put("weeklyCapMinutes", 720);
        body.put("monthlyCapMinutes", 2880);
        body.put("minimumOtMinutes", 30);
        body.put("weekdayMultiplier", new BigDecimal("1.50"));
        body.put("weekendMultiplier", new BigDecimal("2.00"));
        body.put("holidayMultiplier", new BigDecimal("3.00"));
        body.put("approvalRequired", true);
        body.put("effectiveFrom", LocalDate.now().minusMonths(1).toString());
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.PUT, "/api/v1/attendance/policies/overtime",
                body, admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("overtimePolicyId").asString();
    }

    private void enableCompOff(Session admin) {
        ResponseEntity<JsonNode> current = exchange(
                HttpMethod.GET, "/api/v1/attendance/policies/current",
                null, admin.token());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode policy = current.getBody();

        Map<String, Object> body = new HashMap<>();
        body.put("policyName", policy.get("policyName").asString());
        body.put("standardStartTime", policy.get("standardStartTime").asString());
        body.put("standardEndTime", policy.get("standardEndTime").asString());
        body.put("gracePeriodMinutes", policy.get("gracePeriodMinutes").asInt());
        body.put("earlyDepartureGraceMinutes",
                policy.get("earlyDepartureGraceMinutes").asInt());
        body.put("halfDayMinimumMinutes",
                policy.get("halfDayMinimumMinutes").asInt());
        body.put("fullDayMinimumMinutes",
                policy.get("fullDayMinimumMinutes").asInt());
        body.put("weeklyOffDays", List.of(6, 7));
        body.put("maxRegularizationDaysBack",
                policy.get("maxRegularizationDaysBack").asInt());
        body.put("compOffEnabled", true);
        body.put("compOffExpiryDays", 90);
        body.put("compOffRequiresApproval", false);
        body.put("compOffMinWorkedMinutes", 480);
        body.put("active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT, "/api/v1/attendance/policies/current",
                body, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("compOffEnabled").asBoolean()).isTrue();
    }

    private String createCompensatoryType(Session admin) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeCode", "COMPENSATORY");
        body.put("leaveTypeName", "Compensatory Off");
        body.put("paid", true);
        body.put("description", "Comp-off earned for holiday work");
        body.put("active", true);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/leave/types", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("leaveTypeId").asString();
    }

    private Map<String, Object> leavePolicyBody(String leaveTypeId) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", new BigDecimal("12.00"));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        return body;
    }

    private void createHoliday(Session admin, LocalDate date) {
        Map<String, Object> body = new HashMap<>();
        body.put("holidayDate", date.toString());
        body.put("holidayName", "Phase 13 Holiday");
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/attendance/holidays", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private void insertCompletedAttendance(
            java.util.UUID tenantId,
            String employeeId,
            LocalDate date,
            int startHour,
            int startMinute,
            int endHour,
            int endMinute,
            int workedMinutes) {
        Timestamp expectedStart = Timestamp.from(
                date.atTime(LocalTime.of(startHour, startMinute))
                        .atZone(TENANT_ZONE).toInstant());
        Timestamp expectedEnd = Timestamp.from(
                date.atTime(LocalTime.of(endHour, endMinute))
                        .atZone(TENANT_ZONE).toInstant());
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        owner.update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status,
                     expected_start_at, expected_end_at, check_in_at, check_out_at,
                     check_in_source, check_out_source, break_minutes,
                     worked_minutes, created_by, updated_by)
                VALUES (?, ?::uuid, ?, 'PRESENT', ?, ?, ?, ?,
                        'HR_MANUAL', 'HR_MANUAL', 60, ?, ?, ?)
                """,
                tenantId, employeeId, date,
                expectedStart, expectedEnd, expectedStart, expectedEnd,
                workedMinutes, SYSTEM_ACTOR, SYSTEM_ACTOR);
    }
}
