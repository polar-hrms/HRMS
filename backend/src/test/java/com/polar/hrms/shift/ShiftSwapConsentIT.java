package com.polar.hrms.shift;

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
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-SHIFT-001: requester -> target consent -> manager/HR review.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftSwapConsentIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void swapNeedsTargetConsentBeforeReview() {
        Session admin = registerAndLogin("swap-consent");
        String requesterId = createEmployee(admin, admin.email(), "Rita", "Requester");
        String email = "target-" + admin.slug() + "@example.com";
        Session target = createTenantUserWithRole(admin, email, "EMPLOYEE");
        String targetId = createEmployee(admin, email, "Tara", "Target");
        // The requester (admin) cannot review their own swap, so a separate HR
        // administrator reviews it.
        String reviewerEmail = "reviewer-" + admin.slug() + "@example.com";
        Session reviewer = createTenantUserWithRole(
                admin, reviewerEmail, "HR_ADMIN");
        JsonNode dayShift = createShift(
                admin, "DAY", "Day Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        JsonNode nightShift = createShift(
                admin, "NIGHT", "Night Shift", "22:00:00", "06:00:00", List.of(1, 2, 3, 4, 5));
        LocalDate today = LocalDate.now();
        assertThat(assign(admin, requesterId, dayShift.get("shiftId").asString(),
                today.minusDays(10), null, "Initial").getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(assign(admin, targetId, nightShift.get("shiftId").asString(),
                today.minusDays(10), null, "Initial").getStatusCode()).isEqualTo(HttpStatus.CREATED);

        LocalDate swapDate = today.plusDays(2);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap",
                Map.of("targetEmployeeId", targetId,
                        "swapDate", swapDate.toString(),
                        "reason", "Family event"),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String swapId = created.getBody().get("swapRequestId").asString();
        assertThat(created.getBody().get("status").asString())
                .isEqualTo("AWAITING_TARGET_CONSENT");
        assertThat(created.getBody().get("consentStatus").asString()).isEqualTo("PENDING");

        ResponseEntity<JsonNode> reviewBeforeConsent = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + swapId + "/approve",
                Map.of(),
                admin.token());
        assertThat(reviewBeforeConsent.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(reviewBeforeConsent.getBody().get("code").asString())
                .isEqualTo("SHIFT_SWAP_CONSENT_PENDING");

        ResponseEntity<JsonNode> wrongActor = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + swapId + "/accept",
                Map.of(),
                admin.token());
        assertThat(wrongActor.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongActor.getBody().get("code").asString())
                .isEqualTo("SHIFT_SWAP_NOT_TARGET");

        ResponseEntity<JsonNode> accepted = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + swapId + "/accept",
                Map.of("remarks", "Happy to swap"),
                target.token());
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accepted.getBody().get("status").asString()).isEqualTo("PENDING");
        assertThat(accepted.getBody().get("consentStatus").asString()).isEqualTo("ACCEPTED");
        assertThat(accepted.getBody().get("consentRecordedBy").asString())
                .isEqualTo(targetId);
        assertThat(accepted.getBody().get("consentRemarks").asString())
                .isEqualTo("Happy to swap");

        ResponseEntity<JsonNode> again = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + swapId + "/accept",
                Map.of(),
                target.token());
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code").asString())
                .isEqualTo("SHIFT_SWAP_CONSENT_ALREADY_RECORDED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer historyRows = owner.queryForObject("""
                SELECT COUNT(*) FROM polar_shift.shift_swap_consent_history
                WHERE tenant_id = ? AND swap_request_id = ? AND decision = 'ACCEPTED'
                """, Integer.class, admin.tenantId(), UUID.fromString(swapId));
        assertThat(historyRows).isEqualTo(1);
        Integer auditRows = owner.queryForObject("""
                SELECT COUNT(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'SHIFT_SWAP_CONSENT_RECORDED'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(swapId));
        assertThat(auditRows).isEqualTo(1);
        Integer targetInbox = owner.queryForObject("""
                SELECT COUNT(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'SHIFT_SWAP_CONSENT_PENDING'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(swapId));
        assertThat(targetInbox).isEqualTo(1);

        ResponseEntity<JsonNode> approved = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + swapId + "/approve",
                Map.of("remarks", "Approved"),
                reviewer.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");

        // A declined swap closes without reaching review.
        LocalDate declineDate = today.plusDays(3);
        ResponseEntity<JsonNode> second = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap",
                Map.of("targetEmployeeId", targetId,
                        "swapDate", declineDate.toString(),
                        "reason", "Clinic visit"),
                admin.token());
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondId = second.getBody().get("swapRequestId").asString();
        ResponseEntity<JsonNode> declined = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + secondId + "/decline",
                Map.of("remarks", "Cannot do that day"),
                target.token());
        assertThat(declined.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(declined.getBody().get("status").asString()).isEqualTo("DECLINED");
        assertThat(declined.getBody().get("consentStatus").asString()).isEqualTo("DECLINED");
        ResponseEntity<JsonNode> reviewDeclined = exchange(
                HttpMethod.POST,
                "/api/v1/shifts/swap/" + secondId + "/approve",
                Map.of(),
                reviewer.token());
        assertThat(reviewDeclined.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(reviewDeclined.getBody().get("code").asString())
                .isEqualTo("SHIFT_SWAP_CONSENT_PENDING");
    }

    private Session createTenantUserWithRole(Session admin, String email, String roleCode) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantUserId = UUID.randomUUID();
        UUID systemActor = UUID.fromString("00000000-0000-0000-0000-000000000000");
        String passwordHash = owner.queryForObject("""
                SELECT password_hash FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, String.class, admin.tenantId(), admin.email());
        owner.update("""
                INSERT INTO polar_tenant.tenant_users
                    (tenant_user_id, tenant_id, email, password_hash, display_name,
                     is_tenant_admin, email_verified, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, FALSE, TRUE, 1, TRUE, FALSE, ?, ?)
                """,
                tenantUserId,
                admin.tenantId(),
                email,
                passwordHash,
                "Tara Target",
                systemActor,
                systemActor);
        UUID roleId = owner.queryForObject("""
                SELECT role_id FROM polar_iam.iam_roles
                WHERE code = ? AND tenant_id IS NULL
                """, UUID.class, roleCode);
        owner.update("""
                INSERT INTO polar_iam.iam_user_role_assignments
                    (user_role_assignment_id, tenant_id, tenant_user_id, role_id,
                     created_by, updated_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """,
                admin.tenantId(),
                tenantUserId,
                roleId,
                systemActor,
                systemActor);
        return login(email);
    }
}
