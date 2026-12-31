package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.notif.service.WorkflowNotifier;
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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-NOTIF-001/002, WF-ATT-005: workflow events create inbox rows and outbox
 * email rows, the inbox API is self-scoped and tenant-isolated, and emitting
 * the same event again is idempotent.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class WorkflowNotificationIT extends AttendanceITSupport {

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

    @Test
    void regularizationWorkflowCreatesInboxAndOutboxNotifications() {
        Session admin = registerAndLogin("notif-inbox");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "notif-inbox-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Notif", "Employee");
        String employeeId = findEmployeeId(admin, employee.email());
        LocalDate date = LocalDate.now().minusDays(1);

        ResponseEntity<JsonNode> created = submit(
                employee, date, date + "T09:00:00", date + "T18:00:00");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = created.getBody().get("regularizationRequestId").asString();

        // Reviewers (HR/Tenant Admin) get the pending notification.
        ResponseEntity<JsonNode> adminUnread = exchange(
                HttpMethod.GET, "/api/v1/notifications/unread-count", null, admin.token());
        assertThat(adminUnread.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminUnread.getBody().get("unreadCount").asLong()).isEqualTo(1L);

        ResponseEntity<JsonNode> adminInbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=10", null, admin.token());
        assertThat(adminInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminInbox.getBody().get("totalElements").asLong()).isEqualTo(1L);
        JsonNode pending = adminInbox.getBody().get("content").get(0);
        assertThat(pending.get("templateCode").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_PENDING");
        assertThat(pending.get("entityId").asString()).isEqualTo(requestId);
        assertThat(pending.get("read").asBoolean()).isFalse();

        // The applicant has nothing yet.
        ResponseEntity<JsonNode> employeeUnread = exchange(
                HttpMethod.GET, "/api/v1/notifications/unread-count", null, employee.token());
        assertThat(employeeUnread.getBody().get("unreadCount").asLong()).isZero();

        // Approval notifies the owner and lets the admin mark the reviewer row read.
        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of("reviewRemarks", "Approved"),
                admin.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> employeeInbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=10", null, employee.token());
        assertThat(employeeInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(employeeInbox.getBody().get("totalElements").asLong()).isEqualTo(1L);
        JsonNode approvedNotification = employeeInbox.getBody().get("content").get(0);
        assertThat(approvedNotification.get("templateCode").asString())
                .isEqualTo("ATTENDANCE_REGULARIZATION_APPROVED");
        assertThat(approvedNotification.get("read").asBoolean()).isFalse();
        String notificationId = approvedNotification.get("notificationId").asString();

        ResponseEntity<JsonNode> read = exchange(
                HttpMethod.POST, "/api/v1/notifications/" + notificationId + "/read",
                null, employee.token());
        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(read.getBody().get("read").asBoolean()).isTrue();
        assertThat(read.getBody().get("readAt").isNull()).isFalse();

        ResponseEntity<JsonNode> afterRead = exchange(
                HttpMethod.GET, "/api/v1/notifications/unread-count", null, employee.token());
        assertThat(afterRead.getBody().get("unreadCount").asLong()).isZero();

        // Admin marks all read.
        ResponseEntity<JsonNode> allRead = exchange(
                HttpMethod.POST, "/api/v1/notifications/read-all", null, admin.token());
        assertThat(allRead.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(allRead.getBody().get("unreadCount").asLong()).isZero();

        // Outbox rows were delivered (dev logging email service records the send).
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Long sent = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_outbox
                 WHERE tenant_id = ?::uuid AND template_code = 'ATTENDANCE_REGULARIZATION_APPROVED'
                   AND status = 'SENT'
                """, Long.class, admin.tenantId().toString());
        assertThat(sent).isEqualTo(1L);

        // Idempotency: emitting the same event again inserts nothing and does not re-send.
        transactionCallback.executeInTenant(admin.tenantId(), () -> {
            workflowNotifier.notifyEmployee(admin.tenantId(), UUID.fromString(employeeId),
                    "ATTENDANCE_REGULARIZATION_APPROVED", "ATTENDANCE_REGULARIZATION",
                    UUID.fromString(requestId), "/attendance/regularization",
                    Map.of("attendanceDate", date.toString()));
            return null;
        });
        Long inboxRows = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ?::uuid AND template_code = 'ATTENDANCE_REGULARIZATION_APPROVED'
                """, Long.class, admin.tenantId().toString());
        Long outboxRows = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_outbox
                 WHERE tenant_id = ?::uuid AND template_code = 'ATTENDANCE_REGULARIZATION_APPROVED'
                """, Long.class, admin.tenantId().toString());
        assertThat(inboxRows).isEqualTo(1L);
        assertThat(outboxRows).isEqualTo(1L);
    }

    @Test
    void inboxIsTenantIsolatedAndSelfScoped() {
        Session first = registerAndLogin("notif-tenant-a");
        Session firstEmployee = createTenantUserWithRole(
                POSTGRES, first, "notif-a-" + first.slug() + "@example.com",
                "EMPLOYEE", "Notif", "TenantA");
        LocalDate date = LocalDate.now().minusDays(1);
        assertThat(submit(firstEmployee, date, date + "T09:00:00", null).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> firstInbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=10", null, first.token());
        String firstNotificationId = firstInbox.getBody().get("content").get(0)
                .get("notificationId").asString();

        Session second = registerAndLogin("notif-tenant-b");
        ResponseEntity<JsonNode> secondInbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=10", null, second.token());
        assertThat(secondInbox.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondInbox.getBody().get("totalElements").asLong()).isZero();

        ResponseEntity<JsonNode> crossTenantRead = exchange(
                HttpMethod.POST, "/api/v1/notifications/" + firstNotificationId + "/read",
                null, second.token());
        assertThat(crossTenantRead.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Employee in the same tenant cannot see the admin's reviewer notification.
        Session employee = createTenantUserWithRole(
                POSTGRES, first, "notif-self-" + first.slug() + "@example.com",
                "EMPLOYEE", "Notif", "Other");
        ResponseEntity<JsonNode> ownInbox = exchange(
                HttpMethod.GET, "/api/v1/notifications?size=10", null, employee.token());
        assertThat(ownInbox.getBody().get("totalElements").asLong()).isZero();
    }

    @Test
    void hrCannotApproveOwnRegularization() {
        Session admin = registerAndLogin("notif-self-review");
        LocalDate date = LocalDate.now().minusDays(1);
        ResponseEntity<JsonNode> created = submit(admin, date, date + "T09:30:00", null);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = created.getBody().get("regularizationRequestId").asString();

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/attendance/regularization/" + requestId + "/approve",
                Map.of("reviewRemarks", "Self approval attempt"),
                admin.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_SELF_REVIEW_FORBIDDEN");
    }

    @Test
    void employeeCannotReadNotificationsWithoutPermission() {
        ResponseEntity<JsonNode> anonymous = exchange(
                HttpMethod.GET, "/api/v1/notifications", null, null);
        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<JsonNode> submit(
            Session employee,
            LocalDate date,
            String requestedCheckIn,
            String requestedCheckOut) {
        Map<String, Object> body = new HashMap<>();
        body.put("attendanceDate", date.toString());
        if (requestedCheckIn != null) {
            body.put("requestedCheckIn", requestedCheckIn);
        }
        if (requestedCheckOut != null) {
            body.put("requestedCheckOut", requestedCheckOut);
        }
        body.put("reason", "Biometric device did not capture the punch");
        return exchange(
                HttpMethod.POST, "/api/v1/attendance/regularization", body, employee.token());
    }
}
