package com.polar.hrms.privacy;

import com.polar.hrms.support.PlatformAuthTestHelper;
import com.polar.hrms.att.AttendanceITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M10-05: personal-data breach register with status transitions,
 * deadline reminders, audit trail, platform scope and cross-tenant denial.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class BreachRegisterIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void platformIncidentLinksOneOrMoreAffectedTenants() {
        Session first = registerAndLogin("breach-multi-a");
        Session second = registerAndLogin("breach-multi-b");
        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);

        Map<String, Object> body = new HashMap<>();
        body.put("title", "Multi-tenant platform exposure");
        body.put("description", "Two tenant exports were exposed.");
        body.put("category", "CONFIDENTIALITY");
        body.put("severity", "HIGH");
        body.put("affectedTenantIds", java.util.List.of(first.tenantId(), second.tenantId()));
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/platform/privacy/breach-incidents", body, platformToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String incidentId = created.getBody().get("incidentId").asString();
        JsonNode affected = created.getBody().get("affectedTenantIds");
        assertThat(affected.isArray()).isTrue();
        assertThat(affected.size()).isEqualTo(2);
        java.util.List<String> ids = new java.util.ArrayList<>();
        affected.forEach(node -> ids.add(node.asString()));
        assertThat(ids).containsExactlyInAnyOrder(first.tenantId().toString(), second.tenantId().toString());

        Integer joinRows = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_priv.priv_breach_incident_affected_tenants
                WHERE incident_id = ?::uuid
                """, Integer.class, incidentId);
        assertThat(joinRows).isEqualTo(2);

        ResponseEntity<JsonNode> replaced = exchange(HttpMethod.PATCH,
                "/api/v1/platform/privacy/breach-incidents/" + incidentId,
                Map.of("status", "ASSESSED",
                        "affectedTenantIds", java.util.List.of(second.tenantId())),
                platformToken);
        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replaced.getBody().get("affectedTenantIds").size()).isEqualTo(1);
        assertThat(replaced.getBody().get("affectedTenantIds").get(0).asString())
                .isEqualTo(second.tenantId().toString());

        ResponseEntity<JsonNode> unknownTenant = exchange(HttpMethod.POST,
                "/api/v1/platform/privacy/breach-incidents",
                Map.of("title", "Unknown tenant", "description", "Bad tenant id",
                        "category", "INTEGRITY", "severity", "LOW",
                        "affectedTenantIds", java.util.List.of(UUID.randomUUID().toString())),
                platformToken);
        assertThat(unknownTenant.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(unknownTenant.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> tenantCrossLink = exchange(HttpMethod.POST,
                "/api/v1/privacy/breach-incidents",
                Map.of("title", "Tenant cross link", "description", "Other tenant",
                        "category", "INTEGRITY", "severity", "LOW",
                        "affectedTenantIds", java.util.List.of(second.tenantId().toString())),
                first.token());
        assertThat(tenantCrossLink.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tenantCrossLink.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void recordsTransitionsRemindsAuditsAndIsolatesTenants() {
        Session admin = registerAndLogin("breach-a");
        Session ordinary = createTenantUserWithRole(
                POSTGRES, admin, "breach-ordinary-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Ordinary", "User");

        // Ordinary tenant users cannot access the breach register.
        ResponseEntity<JsonNode> forbiddenList = exchange(HttpMethod.GET,
                "/api/v1/privacy/breach-incidents", null, ordinary.token());
        assertThat(forbiddenList.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> forbiddenCreate = exchange(HttpMethod.POST,
                "/api/v1/privacy/breach-incidents",
                Map.of("title", "Denied", "description", "Denied",
                        "category", "CONFIDENTIALITY", "severity", "LOW"),
                ordinary.token());
        assertThat(forbiddenCreate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        Instant detected = Instant.now().minus(60, ChronoUnit.HOURS);
        Map<String, Object> createBody = new HashMap<>();
        createBody.put("title", "Exposed export link");
        createBody.put("description", "A personal-data export link was shared with a third party.");
        createBody.put("category", "CONFIDENTIALITY");
        createBody.put("severity", "HIGH");
        createBody.put("detectedAt", detected.toString());
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/privacy/breach-incidents", createBody, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String incidentId = created.getBody().get("incidentId").asString();
        String reference = created.getBody().get("referenceNumber").asString();
        assertThat(reference).startsWith("BR-");
        assertThat(created.getBody().get("status").asString()).isEqualTo("DETECTED");
        assertThat(created.getBody().get("scope").asString()).isEqualTo("TENANT");
        // PADM-018 official-source re-check: DPDP Rule 7 intimation is
        // without delay (0 hours) and the detailed report is due in 72 hours.
        assertThat(Instant.parse(created.getBody().get("boardNotificationDeadline").asString()))
                .isEqualTo(detected);
        assertThat(Instant.parse(created.getBody().get("detailedReportDeadline").asString()))
                .isEqualTo(detected.plus(72, ChronoUnit.HOURS));
        assertThat(Instant.parse(created.getBody().get("certInDueAt").asString()))
                .isEqualTo(detected.plus(6, ChronoUnit.HOURS));
        assertThat(Instant.parse(created.getBody().get("dpdpDetailedDueAt").asString()))
                .isEqualTo(detected.plus(72, ChronoUnit.HOURS));

        // PADM-018: CERT-In, DPDP initial and DPDP detailed clocks are
        // recorded independently of each other and of the board notification.
        ResponseEntity<JsonNode> clocks = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "DETECTED", "certInReported", true,
                        "dpdpInitialNotified", true, "dpdpDetailedReported", true),
                admin.token());
        assertThat(clocks.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(clocks.getBody().get("certInReportedAt").isNull()).isFalse();
        assertThat(clocks.getBody().get("dpdpInitialNotifiedAt").isNull()).isFalse();
        assertThat(clocks.getBody().get("dpdpDetailedReportedAt").isNull()).isFalse();
        assertThat(clocks.getBody().get("notifiedBoardAt").isNull()).isTrue();
        assertThat(clocks.getBody().get("notifiedAffectedAt").isNull()).isTrue();

        // Invalid transitions are rejected; valid ones set timestamps.
        ResponseEntity<JsonNode> invalid = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "CLOSED"), admin.token());
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(invalid.getBody().get("code").asString())
                .isEqualTo("INVALID_BREACH_STATUS_TRANSITION");

        ResponseEntity<JsonNode> assessed = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "ASSESSED",
                        "rootCause", "Link sharing bug",
                        "remediation", "Access revoked"),
                admin.token());
        assertThat(assessed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assessed.getBody().get("status").asString()).isEqualTo("ASSESSED");
        assertThat(assessed.getBody().get("assessedAt").isNull()).isFalse();

        ResponseEntity<JsonNode> contained = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "CONTAINED"), admin.token());
        assertThat(contained.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(contained.getBody().get("status").asString()).isEqualTo("CONTAINED");

        ResponseEntity<JsonNode> noTarget = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "NOTIFIED"), admin.token());
        assertThat(noTarget.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> notified = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "NOTIFIED",
                        "boardNotified", true, "affectedNotified", true),
                admin.token());
        assertThat(notified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(notified.getBody().get("status").asString()).isEqualTo("NOTIFIED");
        assertThat(notified.getBody().get("notifiedBoardAt").isNull()).isFalse();
        assertThat(notified.getBody().get("notifiedAffectedAt").isNull()).isFalse();

        ResponseEntity<JsonNode> closed = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "CLOSED"), admin.token());
        assertThat(closed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(closed.getBody().get("status").asString()).isEqualTo("CLOSED");
        assertThat(closed.getBody().get("closedAt").isNull()).isFalse();

        ResponseEntity<JsonNode> reopen = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + incidentId,
                Map.of("status", "ASSESSED"), admin.token());
        assertThat(reopen.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Audited evidence export contains the timeline and clock timestamps.
        ResponseEntity<JsonNode> evidence = exchange(HttpMethod.GET,
                "/api/v1/privacy/breach-incidents/" + incidentId + "/evidence",
                null, admin.token());
        assertThat(evidence.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(evidence.getHeaders().getContentDisposition().getFilename())
                .startsWith("breach-evidence-BR-");
        assertThat(evidence.getBody().get("incident").get("referenceNumber").asString())
                .isEqualTo(reference);
        assertThat(evidence.getBody().get("legalNotice").asString())
                .contains("pending counsel sign-off")
                .contains("CERT-In Directions No. 20(3)/2022-CERT-In")
                .contains("G.S.R. 846(E)");
        java.util.List<String> events = new java.util.ArrayList<>();
        evidence.getBody().get("timeline").forEach(node ->
                events.add(node.get("event").asString()));
        assertThat(events).contains("DETECTED", "CERT_IN_REPORTED",
                "DPDP_INITIAL_NOTIFIED", "DPDP_DETAILED_REPORTED", "CLOSED");

        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/privacy/breach-incidents", null, admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().size()).isEqualTo(1);
        assertThat(list.getBody().get(0).get("referenceNumber").asString())
                .isEqualTo(reference);

        // Audit and internal security-contact notifications exist.
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Integer> audits = new HashMap<>();
        for (Map<String, Object> row : owner.queryForList("""
                SELECT action, count(*) AS total FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action LIKE 'BREACH_INCIDENT_%'
                GROUP BY action
                """, admin.tenantId())) {
            audits.put((String) row.get("action"),
                    ((Number) row.get("total")).intValue());
        }
        assertThat(audits.get("BREACH_INCIDENT_RECORDED")).isEqualTo(1);
        assertThat(audits.get("BREACH_INCIDENT_NOTIFIED")).isGreaterThanOrEqualTo(1);
        assertThat(audits.get("BREACH_INCIDENT_CLOSED")).isGreaterThanOrEqualTo(1);
        Boolean evidenceAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BREACH_EVIDENCE_EXPORTED'
                """, Boolean.class, admin.tenantId());
        assertThat(evidenceAudit).isTrue();
        Integer createdNotifications = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BREACH_INCIDENT_RECORDED'
                """, Integer.class, admin.tenantId());
        assertThat(createdNotifications).isGreaterThanOrEqualTo(1);

        // A second open incident within 24h of the board deadline triggers one
        // reminder, then the job suppresses repeat reminders.
        Map<String, Object> dueBody = new HashMap<>(createBody);
        dueBody.put("title", "Recent incident due soon");
        ResponseEntity<JsonNode> due = exchange(HttpMethod.POST,
                "/api/v1/privacy/breach-incidents", dueBody, admin.token());
        assertThat(due.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> reminderRun = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/BREACH_DEADLINE_REMINDER/run", null, admin.token());
        assertThat(reminderRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reminderRun.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(reminderRun.getBody().get("processedCount").asInt()).isGreaterThanOrEqualTo(1);
        Integer reminders = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'BREACH_DEADLINE_REMINDER'
                """, Integer.class, admin.tenantId());
        assertThat(reminders).isGreaterThanOrEqualTo(1);
        Boolean reminderAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'BREACH_DEADLINE_REMINDER_SENT'
                """, Boolean.class, admin.tenantId());
        assertThat(reminderAudit).isTrue();

        ResponseEntity<JsonNode> reminderAgain = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/BREACH_DEADLINE_REMINDER/run", null, admin.token());
        assertThat(reminderAgain.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reminderAgain.getBody().get("processedCount").asInt()).isZero();

        // Platform admin manages platform incidents; tenant admin cannot.
        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);
        ResponseEntity<JsonNode> platformCreate = exchange(HttpMethod.POST,
                "/api/v1/platform/privacy/breach-incidents",
                Map.of("title", "Platform key exposure",
                        "description", "A platform support key was exposed.",
                        "category", "CONFIDENTIALITY", "severity", "CRITICAL"),
                platformToken);
        assertThat(platformCreate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(platformCreate.getBody().get("scope").asString()).isEqualTo("PLATFORM");
        String platformIncidentId = platformCreate.getBody().get("incidentId").asString();
        ResponseEntity<JsonNode> platformPatch = exchange(HttpMethod.PATCH,
                "/api/v1/platform/privacy/breach-incidents/" + platformIncidentId,
                Map.of("status", "CONTAINED"), platformToken);
        assertThat(platformPatch.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> platformList = exchange(HttpMethod.GET,
                "/api/v1/platform/privacy/breach-incidents", null, platformToken);
        assertThat(platformList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(platformList.getBody().size()).isGreaterThanOrEqualTo(3);
        ResponseEntity<JsonNode> tenantForbiddenPlatform = exchange(HttpMethod.POST,
                "/api/v1/platform/privacy/breach-incidents",
                Map.of("title", "Denied", "description", "Denied",
                        "category", "CONFIDENTIALITY", "severity", "LOW"),
                admin.token());
        assertThat(tenantForbiddenPlatform.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Cross-tenant access is denied and lists are isolated.
        Session other = registerAndLogin("breach-b");
        ResponseEntity<JsonNode> otherIncident = exchange(HttpMethod.POST,
                "/api/v1/privacy/breach-incidents",
                Map.of("title", "Other tenant incident",
                        "description", "Belongs to tenant B",
                        "category", "INTEGRITY", "severity", "MEDIUM"),
                other.token());
        assertThat(otherIncident.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String otherId = otherIncident.getBody().get("incidentId").asString();
        ResponseEntity<JsonNode> crossGet = exchange(HttpMethod.GET,
                "/api/v1/privacy/breach-incidents/" + otherId, null, admin.token());
        assertThat(crossGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> crossPatch = exchange(HttpMethod.PATCH,
                "/api/v1/privacy/breach-incidents/" + otherId,
                Map.of("status", "ASSESSED"), admin.token());
        assertThat(crossPatch.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> otherList = exchange(HttpMethod.GET,
                "/api/v1/privacy/breach-incidents", null, other.token());
        assertThat(otherList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherList.getBody().size()).isEqualTo(1);
        assertThat(otherList.getBody().get(0).get("title").asString())
                .isEqualTo("Other tenant incident");

        Integer visibleForOther = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM polar_priv.priv_breach_incidents
                """, Integer.class);
        assertThat(visibleForOther).isZero();
    }
}
