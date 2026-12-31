package com.polar.hrms.notif;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.lev.LeaveITSupport;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.platform.service.NotificationTemplateResolver;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M8-01: overtime, missing-punch, shift assignment/rotation and leave
 * encashment events emit in-app + outbox notifications in the business
 * transaction, dedupe repeated emissions, stay tenant-isolated, and resolve
 * through seeded platform templates with tenant copy-on-write overrides.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NotificationCoverageIT extends LeaveITSupport {

    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final List<String> COVERAGE_TEMPLATE_CODES = List.of(
            "OVERTIME_APPROVAL_PENDING",
            "OVERTIME_APPROVED",
            "OVERTIME_REJECTED",
            "MISSING_PUNCH_DETECTED",
            "MISSING_PUNCH_RESOLVED",
            "SHIFT_ASSIGNED",
            "SHIFT_ASSIGNMENT_ENDED",
            "SHIFT_ROTATION_ASSIGNED",
            "SHIFT_ROTATION_ENDED",
            "LEAVE_ENCASHMENT_REQUESTED",
            "LEAVE_ENCASHMENT_APPROVED",
            "LEAVE_ENCASHMENT_REJECTED");

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private WorkflowNotifier workflowNotifier;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private NotificationTemplateResolver templateResolver;

    @Test
    void overtimeCreationApprovalAndRejectCreateNotificationsAndDedupe() {
        Session admin = registerAndLogin("notif-ot");
        String firstEmail = "ot-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, firstEmail, "EMPLOYEE", "Owen", "Overtime");
        String employeeId = findEmployeeId(admin, firstEmail);
        configureOvertimePolicy(admin);

        LocalDate date = LocalDate.now(TENANT_ZONE).minusDays(1);
        insertCompletedAttendance(admin.tenantId(), employeeId, date);
        runJob(admin, "OVERTIME_CALCULATION");

        JsonNode entry = firstEntry(admin, employeeId, date);
        String entryId = entry.get("overtimeEntryId").asString();
        assertThat(entry.get("approvalStatus").asString()).isEqualTo("PENDING");

        // The approver (HR/tenant admin) receives the pending review in-app + email.
        assertThat(inboxCount(admin.tenantId(), "OVERTIME_APPROVAL_PENDING", entryId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "OVERTIME_APPROVAL_PENDING", entryId))
                .isEqualTo(1L);
        assertThat(inboxTemplates(admin, "OVERTIME_APPROVAL_PENDING"))
                .contains("OVERTIME_APPROVAL_PENDING");
        assertThat(inboxTemplates(employee, "OVERTIME_APPROVAL_PENDING")).isEmpty();

        // Approval notifies the employee and remains idempotent on re-emission.
        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + entryId + "/approve",
                Map.of("remarks", "Approved"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(employee, "OVERTIME_APPROVED"))
                .containsExactly("OVERTIME_APPROVED");
        assertThat(inboxCount(admin.tenantId(), "OVERTIME_APPROVED", entryId)).isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "OVERTIME_APPROVED", entryId)).isEqualTo(1L);

        transactionCallback.executeInTenant(admin.tenantId(), () -> {
            workflowNotifier.notifyEmployee(
                    admin.tenantId(),
                    UUID.fromString(employeeId),
                    "OVERTIME_APPROVED",
                    "OVERTIME_ENTRY",
                    UUID.fromString(entryId),
                    "/attendance/overtime",
                    Map.of("employeeName", "Owen Overtime", "date", date.toString(),
                            "otMinutes", "150", "reason", ""));
            return null;
        });
        assertThat(inboxCount(admin.tenantId(), "OVERTIME_APPROVED", entryId)).isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "OVERTIME_APPROVED", entryId)).isEqualTo(1L);

        // A second employee's entry exercises the reject path and the same job
        // run does not duplicate the first employee's notification.
        String secondEmail = "ot-reject-" + admin.slug() + "@example.com";
        Session second = createTenantUserWithRole(
                POSTGRES, admin, secondEmail, "EMPLOYEE", "Rita", "Reject");
        String secondEmployeeId = findEmployeeId(admin, secondEmail);
        insertCompletedAttendance(admin.tenantId(), secondEmployeeId, date);
        runJob(admin, "OVERTIME_CALCULATION");
        JsonNode secondEntry = firstEntry(admin, secondEmployeeId, date);
        String secondEntryId = secondEntry.get("overtimeEntryId").asString();

        ResponseEntity<JsonNode> rejected = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/overtime/" + secondEntryId + "/reject",
                Map.of("remarks", "Not approved"),
                admin.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(second, "OVERTIME_REJECTED"))
                .containsExactly("OVERTIME_REJECTED");
        assertThat(inboxCount(admin.tenantId(), "OVERTIME_REJECTED", secondEntryId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "OVERTIME_REJECTED", secondEntryId))
                .isEqualTo(1L);
        assertThat(inboxCount(admin.tenantId(), "OVERTIME_APPROVAL_PENDING", entryId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "OVERTIME_APPROVAL_PENDING", entryId))
                .isEqualTo(1L);
    }

    @Test
    void missingPunchDetectionAndRegularizationNotifyEmployeeAndHr() {
        Session admin = registerAndLogin("notif-mp");
        String email = "mp-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Mina", "Punch");
        String employeeId = findEmployeeId(admin, email);
        LocalDate date = LocalDate.now(TENANT_ZONE).minusDays(1);
        insertMissingPunchAttendance(admin.tenantId(), employeeId, date);

        runJob(admin, "MISSING_PUNCH_DETECTION");
        ResponseEntity<JsonNode> punches = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/missing-punches?employeeId=" + employeeId
                        + "&from=" + date + "&to=" + date,
                null,
                admin.token());
        assertThat(punches.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(punches.getBody()).hasSize(1);
        String missingPunchId = punches.getBody().get(0).get("missingPunchId").asString();

        assertThat(inboxTemplates(employee, "MISSING_PUNCH_DETECTED"))
                .containsExactly("MISSING_PUNCH_DETECTED");
        assertThat(inboxTemplates(admin, "MISSING_PUNCH_DETECTED"))
                .contains("MISSING_PUNCH_DETECTED");
        assertThat(inboxCount(admin.tenantId(), "MISSING_PUNCH_DETECTED", missingPunchId))
                .isEqualTo(2L);
        assertThat(outboxCount(admin.tenantId(), "MISSING_PUNCH_DETECTED", missingPunchId))
                .isEqualTo(2L);

        Map<String, Object> regularization = new HashMap<>();
        regularization.put("attendanceDate", date.toString());
        regularization.put("requestedCheckIn", date + "T09:00:00");
        regularization.put("requestedCheckOut", date + "T18:00:00");
        regularization.put("reason", "Biometric device did not capture the punch");
        ResponseEntity<JsonNode> submitted = exchange(
                HttpMethod.POST, "/api/v1/attendance/regularization",
                regularization, employee.token());
        assertThat(submitted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String regularizationId = submitted.getBody().get("regularizationRequestId").asString();
        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + regularizationId + "/approve",
                Map.of("reviewRemarks", "Approved"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> resolved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/missing-punches/" + missingPunchId + "/regularize",
                Map.of("regularizationRequestId", regularizationId, "notes", "Regularized"),
                admin.token());
        assertThat(resolved.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(inboxTemplates(employee, "MISSING_PUNCH_RESOLVED"))
                .containsExactly("MISSING_PUNCH_RESOLVED");
        assertThat(inboxTemplates(admin, "MISSING_PUNCH_RESOLVED"))
                .contains("MISSING_PUNCH_RESOLVED");
        assertThat(inboxCount(admin.tenantId(), "MISSING_PUNCH_RESOLVED", missingPunchId))
                .isEqualTo(2L);
        assertThat(outboxCount(admin.tenantId(), "MISSING_PUNCH_RESOLVED", missingPunchId))
                .isEqualTo(2L);
    }

    @Test
    void shiftAssignmentAndRotationStartEndNotifyEmployeeAndStayTenantIsolated() {
        Session admin = registerAndLogin("notif-shift");
        String email = "shift-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Sara", "Shift");
        String employeeId = findEmployeeId(admin, email);
        JsonNode shift = createShift(
                admin, "NS-A", "Shift A", "09:00", "18:00", List.of(1, 2, 3, 4, 5));
        String shiftId = shift.get("shiftId").asString();
        LocalDate start = LocalDate.now().plusDays(1);

        Map<String, Object> assignment = new HashMap<>();
        assignment.put("shiftId", shiftId);
        assignment.put("effectiveFrom", start.toString());
        ResponseEntity<JsonNode> assigned = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                assignment,
                admin.token());
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String assignmentId = assigned.getBody().get("shiftAssignmentId").asString();

        assertThat(inboxTemplates(employee, "SHIFT_ASSIGNED"))
                .containsExactly("SHIFT_ASSIGNED");
        assertThat(inboxCount(admin.tenantId(), "SHIFT_ASSIGNED", assignmentId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "SHIFT_ASSIGNED", assignmentId))
                .isEqualTo(1L);

        ResponseEntity<JsonNode> ended = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/shift-assignments/"
                        + assignmentId + "/end",
                Map.of("effectiveTo", start.toString()),
                admin.token());
        assertThat(ended.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(employee, "SHIFT_ASSIGNMENT_ENDED"))
                .containsExactly("SHIFT_ASSIGNMENT_ENDED");
        assertThat(inboxCount(admin.tenantId(), "SHIFT_ASSIGNMENT_ENDED", assignmentId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "SHIFT_ASSIGNMENT_ENDED", assignmentId))
                .isEqualTo(1L);

        Map<String, Object> patternBody = new HashMap<>();
        patternBody.put("patternCode", "NS-ROT");
        patternBody.put("patternName", "Notification Rotation");
        patternBody.put("cycleDays", 2);
        patternBody.put("shiftSequence", List.of(
                Map.of("shiftId", shiftId, "daysCount", 2)));
        patternBody.put("active", true);
        ResponseEntity<JsonNode> pattern = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-patterns",
                patternBody, admin.token());
        assertThat(pattern.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String patternId = pattern.getBody().get("rotationPatternId").asString();

        LocalDate rotationStart = start.plusDays(1);
        Map<String, Object> rotation = new HashMap<>();
        rotation.put("employeeId", employeeId);
        rotation.put("rotationPatternId", patternId);
        rotation.put("patternOffset", 0);
        rotation.put("effectiveFrom", rotationStart.toString());
        ResponseEntity<JsonNode> rotationAssigned = exchange(
                HttpMethod.POST, "/api/v1/shifts/rotation-assignments",
                rotation, admin.token());
        assertThat(rotationAssigned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String rotationAssignmentId = rotationAssigned.getBody()
                .get("rotationAssignmentId").asString();

        assertThat(inboxTemplates(employee, "SHIFT_ROTATION_ASSIGNED"))
                .contains("SHIFT_ROTATION_ASSIGNED");
        assertThat(inboxCount(admin.tenantId(), "SHIFT_ROTATION_ASSIGNED",
                rotationAssignmentId)).isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "SHIFT_ROTATION_ASSIGNED",
                rotationAssignmentId)).isEqualTo(1L);

        ResponseEntity<JsonNode> rotationEnded = exchange(
                HttpMethod.PATCH,
                "/api/v1/shifts/rotation-assignments/" + rotationAssignmentId + "/end",
                Map.of("effectiveTo", rotationStart.plusDays(1).toString()),
                admin.token());
        assertThat(rotationEnded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(employee, "SHIFT_ROTATION_ENDED"))
                .contains("SHIFT_ROTATION_ENDED");
        assertThat(inboxCount(admin.tenantId(), "SHIFT_ROTATION_ENDED",
                rotationAssignmentId)).isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "SHIFT_ROTATION_ENDED",
                rotationAssignmentId)).isEqualTo(1L);

        // Another tenant has no notification rows for these events and its own
        // inbox stays empty.
        Session otherTenant = registerAndLogin("notif-shift-other");
        assertThat(inboxTemplates(otherTenant, "SHIFT_ASSIGNED")).isEmpty();
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ?::uuid
                """, Long.class, otherTenant.tenantId().toString())).isZero();
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_notif.notif_outbox
                 WHERE tenant_id = ?::uuid
                """, Long.class, otherTenant.tenantId().toString())).isZero();
    }

    @Test
    void leaveEncashmentNotifiesOnCreateApproveAndReject() {
        Scenario scenario = setupScenario(POSTGRES, "notif-enc", true);
        Session admin = scenario.admin();
        Session employee = scenario.employee();
        String employeeId = scenario.employeeId();
        String leaveTypeId = scenario.leaveTypeId();
        int year = LocalDate.now(TENANT_ZONE).getYear();

        JsonNode secondType = createLeaveType(admin, "EL", "Earned Leave", true);
        String secondTypeId = secondType.get("leaveTypeId").asString();
        createLeavePolicy(admin, secondTypeId, new BigDecimal("12.00"), true, null, null);

        ResponseEntity<JsonNode> firstPolicy = createEncashmentPolicy(admin, leaveTypeId);
        assertThat(firstPolicy.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> secondPolicy = createEncashmentPolicy(admin, secondTypeId);
        assertThat(secondPolicy.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> initialized = exchange(
                HttpMethod.POST, "/api/v1/leave/balances/initialize",
                Map.of("year", year), admin.token());
        assertThat(initialized.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> approvedRequest = exchange(
                HttpMethod.POST, "/api/v1/leave/encashment",
                encashmentBody(employeeId, leaveTypeId, year, "Encash approved days"),
                admin.token());
        assertThat(approvedRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String approvedId = approvedRequest.getBody().get("encashmentRequestId").asString();

        assertThat(inboxTemplates(admin, "LEAVE_ENCASHMENT_REQUESTED"))
                .contains("LEAVE_ENCASHMENT_REQUESTED");
        assertThat(inboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_REQUESTED", approvedId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_REQUESTED", approvedId))
                .isEqualTo(1L);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/leave/encashment/" + approvedId + "/approve",
                Map.of("remarks", "Approved"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(employee, "LEAVE_ENCASHMENT_APPROVED"))
                .containsExactly("LEAVE_ENCASHMENT_APPROVED");
        assertThat(inboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_APPROVED", approvedId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_APPROVED", approvedId))
                .isEqualTo(1L);

        ResponseEntity<JsonNode> rejectedRequest = exchange(
                HttpMethod.POST, "/api/v1/leave/encashment",
                encashmentBody(employeeId, secondTypeId, year, "Encash reject days"),
                admin.token());
        assertThat(rejectedRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String rejectedId = rejectedRequest.getBody().get("encashmentRequestId").asString();
        ResponseEntity<JsonNode> rejected = exchange(
                HttpMethod.POST,
                "/api/v1/leave/encashment/" + rejectedId + "/reject",
                Map.of("remarks", "Rejected"),
                admin.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inboxTemplates(employee, "LEAVE_ENCASHMENT_REJECTED"))
                .containsExactly("LEAVE_ENCASHMENT_REJECTED");
        assertThat(inboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_REJECTED", rejectedId))
                .isEqualTo(1L);
        assertThat(outboxCount(admin.tenantId(), "LEAVE_ENCASHMENT_REJECTED", rejectedId))
                .isEqualTo(1L);
    }

    @Test
    void everyCoverageTemplateResolvesInBothChannelsWithTenantOverrides() {
        Session admin = registerAndLogin("notif-tpl");
        Map<String, String> placeholders = Map.of(
                "recipientName", "Asha",
                "employeeName", "Asha Rao",
                "date", "2026-12-22",
                "otMinutes", "90",
                "reason", "Not approved",
                "patternName", "Two and two",
                "shiftName", "Morning",
                "daysRequested", "2.00",
                "year", "2026",
                "leaveTypeName", "Casual Leave");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        for (String code : COVERAGE_TEMPLATE_CODES) {
            for (String channel : List.of("IN_APP", "EMAIL")) {
                Long activeRows = owner.queryForObject("""
                        SELECT count(*) FROM polar_sys.sys_notification_templates
                         WHERE template_code = ? AND channel = ? AND locale = 'en'
                           AND is_active = TRUE AND is_deleted = FALSE
                        """, Long.class, code, channel);
                assertThat(activeRows)
                        .as("seeded platform template %s/%s", code, channel)
                        .isEqualTo(1L);
                var rendered = templateResolver.resolve(
                        admin.tenantId(), code, channel, "en", placeholders);
                assertThat(rendered)
                        .as("resolved template %s/%s", code, channel)
                        .isPresent();
                assertThat(rendered.get().subject()).isNotBlank().doesNotContain("{{");
                assertThat(rendered.get().body()).isNotBlank().doesNotContain("{{");
            }
        }

        // Copy-on-write: a tenant override wins over the platform row.
        UUID systemTemplateId = owner.queryForObject("""
                SELECT template_id FROM polar_sys.sys_notification_templates
                 WHERE template_code = 'OVERTIME_APPROVED' AND channel = 'IN_APP'
                   AND locale = 'en' AND is_active = TRUE AND is_deleted = FALSE
                """, UUID.class);
        transactionCallback.executeInTenant(admin.tenantId(), () -> owner.update("""
                INSERT INTO polar_sys.tenant_notification_templates
                    (tenant_id, sys_template_id, subject_template, body_template,
                     created_by, updated_by)
                VALUES (?::uuid, ?, 'Tenant overtime subject', 'Tenant body for {{employeeName}}',
                        ?, ?)
                """, admin.tenantId().toString(), systemTemplateId, SYSTEM_ACTOR, SYSTEM_ACTOR));
        var overridden = templateResolver.resolve(
                admin.tenantId(), "OVERTIME_APPROVED", "IN_APP", "en", placeholders);
        assertThat(overridden).isPresent();
        assertThat(overridden.get().subject()).isEqualTo("Tenant overtime subject");
        assertThat(overridden.get().body()).isEqualTo("Tenant body for Asha Rao");
    }

    private void configureOvertimePolicy(Session admin) {
        Map<String, Object> body = new HashMap<>();
        body.put("policyName", "Notification Overtime");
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
    }

    private ResponseEntity<JsonNode> createEncashmentPolicy(Session admin, String leaveTypeId) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("maxEncashmentPercent", new BigDecimal("50.00"));
        body.put("eligibilityMonths", 0);
        body.put("encashmentRate", "BASIC");
        body.put("financialYearApplicability", "CURRENT_YEAR");
        body.put("active", true);
        return exchange(
                HttpMethod.POST, "/api/v1/leave/encashment/policies",
                body, admin.token());
    }

    private Map<String, Object> encashmentBody(
            String employeeId, String leaveTypeId, int year, String remarks) {
        Map<String, Object> body = new HashMap<>();
        body.put("employeeId", employeeId);
        body.put("leaveTypeId", leaveTypeId);
        body.put("daysRequested", new BigDecimal("1.00"));
        body.put("balanceYear", year);
        body.put("remarks", remarks);
        return body;
    }

    private void runJob(Session admin, String jobName) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/" + jobName + "/run",
                null,
                admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("status").asString()).isEqualTo("COMPLETED");
    }

    private JsonNode firstEntry(Session admin, String employeeId, LocalDate date) {
        ResponseEntity<JsonNode> entries = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/overtime?employeeId=" + employeeId
                        + "&from=" + date + "&to=" + date,
                null,
                admin.token());
        assertThat(entries.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(entries.getBody()).hasSize(1);
        return entries.getBody().get(0);
    }

    private List<String> inboxTemplates(Session session, String templateCode) {
        ResponseEntity<JsonNode> inbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=50", null, session.token());
        assertThat(inbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        java.util.List<String> matched = new java.util.ArrayList<>();
        for (JsonNode item : inbox.getBody().get("content")) {
            if (templateCode.equals(item.get("templateCode").asString())) {
                matched.add(templateCode);
            }
        }
        return matched;
    }

    private long inboxCount(UUID tenantId, String templateCode, String entityId) {
        return ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ?::uuid AND template_code = ? AND entity_id = ?::uuid
                """, Long.class, tenantId.toString(), templateCode, entityId);
    }

    private long outboxCount(UUID tenantId, String templateCode, String entityId) {
        return ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_notif.notif_outbox
                 WHERE tenant_id = ?::uuid AND template_code = ? AND entity_id = ?::uuid
                   AND status = 'SENT'
                """, Long.class, tenantId.toString(), templateCode, entityId);
    }

    private void insertCompletedAttendance(UUID tenantId, String employeeId, LocalDate date) {
        Timestamp expectedStart = Timestamp.from(
                date.atTime(LocalTime.of(9, 0)).atZone(TENANT_ZONE).toInstant());
        Timestamp expectedEnd = Timestamp.from(
                date.atTime(LocalTime.of(18, 0)).atZone(TENANT_ZONE).toInstant());
        ownerJdbcTemplate(POSTGRES).update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status,
                     expected_start_at, expected_end_at, check_in_at, check_out_at,
                     check_in_source, check_out_source, break_minutes,
                     worked_minutes, created_by, updated_by)
                VALUES (?, ?::uuid, ?, 'PRESENT', ?, ?, ?, ?,
                        'HR_MANUAL', 'HR_MANUAL', 60, 630, ?, ?)
                """,
                tenantId, employeeId, date,
                expectedStart, expectedEnd, expectedStart, expectedEnd,
                SYSTEM_ACTOR, SYSTEM_ACTOR);
    }

    private void insertMissingPunchAttendance(
            UUID tenantId, String employeeId, LocalDate date) {
        Timestamp expectedStart = Timestamp.from(
                date.atTime(LocalTime.of(9, 0)).atZone(TENANT_ZONE).toInstant());
        Timestamp expectedEnd = Timestamp.from(
                date.atTime(LocalTime.of(18, 0)).atZone(TENANT_ZONE).toInstant());
        ownerJdbcTemplate(POSTGRES).update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status,
                     expected_start_at, expected_end_at, break_minutes,
                     created_by, updated_by)
                VALUES (?, ?::uuid, ?, 'ABSENT', ?, ?, 0, ?, ?)
                """,
                tenantId, employeeId, date, expectedStart, expectedEnd,
                SYSTEM_ACTOR, SYSTEM_ACTOR);
    }
}
