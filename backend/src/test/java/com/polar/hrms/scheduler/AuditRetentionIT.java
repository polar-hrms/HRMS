package com.polar.hrms.scheduler;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * GAP-012: the retention job deletes only this tenant's expired audit events,
 * and the append-only trigger still rejects every other delete path.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditRetentionIT extends Phase9ITSupport {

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
    void retentionPurgesOnlyThisTenantsExpiredEvents() {
        Session admin = registerAndLogin("audit-retention");
        Session other = registerAndLogin("audit-retention-other");

        UUID expired = insertEvent(admin.tenantId(), 400);
        UUID recent = insertEvent(admin.tenantId(), 10);
        UUID otherExpired = insertEvent(other.tenantId(), 400);

        JsonNode result = triggerJob(admin, "AUDIT_RETENTION");
        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("processedCount").asInt()).isEqualTo(1);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(eventExists(owner, expired)).isFalse();
        assertThat(eventExists(owner, recent)).isTrue();
        assertThat(eventExists(owner, otherExpired)).isTrue();

        JsonNode purgeEvent = findEvent(
                auditEvents(admin, "action=AUDIT_RETENTION_PURGE&size=10"),
                "AUDIT_RETENTION_PURGE",
                null);
        assertThat(purgeEvent).isNotNull();
        assertThat(purgeEvent.get("safeMetadata").get("purgedCount").asString()).isEqualTo("1");
        assertThat(purgeEvent.get("safeMetadata").get("retentionDays").asString()).isEqualTo("365");
    }

    @Test
    void securityAndWorkflowActionsAreExemptFromTheShortPurge() {
        Session admin = registerAndLogin("audit-retention-exempt");

        UUID oldLogin = insertEvent(admin.tenantId(), 400, "AUTH_LOGIN_FAILED");
        UUID oldRole = insertEvent(admin.tenantId(), 400, "ROLE_CHANGED");
        UUID oldLeave = insertEvent(admin.tenantId(), 400, "LEAVE_APPROVED");
        UUID oldDocument = insertEvent(admin.tenantId(), 400, "EMPLOYEE_DOCUMENT_CREATED");

        JsonNode result = triggerJob(admin, "AUDIT_RETENTION");
        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("processedCount").asInt()).isEqualTo(1);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(eventExists(owner, oldLogin)).isTrue();
        assertThat(eventExists(owner, oldRole)).isTrue();
        assertThat(eventExists(owner, oldLeave)).isTrue();
        assertThat(eventExists(owner, oldDocument)).isFalse();
    }

    @Test
    void anEmptyWindowIsACompletedNoOp() {
        Session admin = registerAndLogin("audit-retention-empty");

        JsonNode result = triggerJob(admin, "AUDIT_RETENTION");

        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("processedCount").asInt()).isZero();
    }

    @Test
    void deleteOutsideTheRetentionTransactionIsStillRejected() {
        Session admin = registerAndLogin("audit-append-only");
        UUID recent = insertEvent(admin.tenantId(), 10);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        assertThatThrownBy(() -> owner.update(
                "DELETE FROM polar_audit.audit_events WHERE audit_id = ?::uuid",
                recent.toString()))
                .hasMessageContaining("append-only");
        assertThat(eventExists(owner, recent)).isTrue();
    }

    @Test
    void theOperationsReadModelListsTheRetentionJob() {
        Session admin = registerAndLogin("audit-retention-model");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/scheduler/jobs",
                null,
                admin.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        boolean listed = false;
        for (JsonNode job : response.getBody()) {
            if ("AUDIT_RETENTION".equals(job.get("jobName").asString())) {
                listed = true;
            }
        }
        assertThat(listed).isTrue();
    }

    private UUID insertEvent(UUID tenantId, int ageDays) {
        return insertEvent(tenantId, ageDays, "EMPLOYEE_UPDATED");
    }

    private UUID insertEvent(UUID tenantId, int ageDays, String action) {
        UUID auditId = UUID.randomUUID();
        ownerJdbcTemplate(POSTGRES).update("""
                INSERT INTO polar_audit.audit_events
                    (audit_id, tenant_id, actor_type, action, entity_type,
                     occurred_at, created_by, created_at)
                VALUES
                    (?, ?::uuid, 'SYSTEM', ?, 'EMPLOYEE',
                     now() - (? || ' days')::interval, ?, now())
                """,
                auditId,
                tenantId,
                action,
                ageDays,
                SYSTEM_ACTOR);
        return auditId;
    }

    private boolean eventExists(JdbcTemplate owner, UUID auditId) {
        Long count = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE audit_id = ?::uuid",
                Long.class,
                auditId.toString());
        return count != null && count > 0;
    }
}
