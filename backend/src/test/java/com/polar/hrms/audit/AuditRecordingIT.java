package com.polar.hrms.audit;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.lev.entity.LeaveApproval;
import com.polar.hrms.lev.repository.LeaveApprovalRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditRecordingIT extends Phase9ITSupport {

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

    @Autowired
    private AuditService auditService;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private LeaveApprovalRepository leaveApprovalRepository;

    @Test
    void auditRowRollsBackWithFailingBusinessWrite() {
        Session admin = registerAndLogin("audit-rollback");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID actorId = owner.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ?::uuid AND email = ?
                """, UUID.class, admin.tenantId(), admin.email());
        UUID marker = UUID.randomUUID();

        // The audit row is written first, then the business write violates the
        // leave-approval foreign key. The shared transaction must discard both.
        assertThatThrownBy(() -> transactionCallback.executeInTenant(
                admin.tenantId(), () -> {
                    auditService.recordSystem(admin.tenantId(), "LEAVE_APPROVED",
                            "LEAVE_REQUEST", marker, Map.of("marker", "rollback"));
                    leaveApprovalRepository.saveAndFlush(new LeaveApproval(
                            admin.tenantId(),
                            UUID.randomUUID(),
                            LeaveApproval.ACTION_APPROVED,
                            actorId,
                            Instant.now(),
                            "forced business failure"));
                    return null;
                }))
                .isInstanceOf(Exception.class);

        Long remaining = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE entity_id = ?::uuid",
                Long.class, marker);
        assertThat(remaining).isZero();
    }

    @Test
    void businessWritesRecordAuditEventsInTheSameTransaction() {
        Session admin = registerAndLogin("audit-record");
        String email = "audit-employee-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Ada", "Audit");

        JsonNode page = auditEvents(
                admin, "action=EMPLOYEE_CREATED&entityType=EMPLOYEE&entityId=" + employeeId);
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);

        JsonNode event = page.get("content").get(0);
        assertThat(event.get("action").asString()).isEqualTo("EMPLOYEE_CREATED");
        assertThat(event.get("tenantId").asString()).isEqualTo(admin.tenantId().toString());
        assertThat(event.get("actorType").asString()).isEqualTo("USER");
        assertThat(event.get("actorUserId").isNull()).isFalse();
        assertThat(event.get("requestId").asString()).isNotBlank();
        assertThat(event.get("entityId").asString()).isEqualTo(employeeId);
        assertThat(event.get("occurredAt").asString()).isNotBlank();

        JsonNode metadata = event.get("safeMetadata");
        assertThat(metadata.get("employeeCode").asString()).isNotBlank();
        assertThat(metadata.has("firstName")).isFalse();
        assertThat(metadata.has("lastName")).isFalse();
        assertThat(metadata.has("officialEmail")).isFalse();
        assertThat(event.toString()).doesNotContain(email);

        updateEmploymentStatus(admin, employeeId, "INACTIVE");

        JsonNode deactivated = auditEvents(admin,
                "action=EMPLOYEE_DEACTIVATED&entityId=" + employeeId).get("content").get(0);
        assertThat(deactivated.get("safeMetadata").get("employmentStatus").asString())
                .isEqualTo("INACTIVE");
    }

    @Test
    void tenantRegistrationWritesSystemAuditEvent() {
        Session admin = registerAndLogin("audit-registration");

        JsonNode page = auditEvents(admin, "action=TENANT_CREATED");
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        JsonNode event = page.get("content").get(0);
        assertThat(event.get("actorType").asString()).isEqualTo("SYSTEM");
        assertThat(event.get("actorUserId").isNull()).isTrue();
        assertThat(event.get("entityId").asString()).isEqualTo(admin.tenantId().toString());
    }

    @Test
    void auditRowsAreAppendOnly() {
        Session admin = registerAndLogin("audit-append");
        createEmployee(admin, "audit-append-" + admin.slug() + "@example.com", "Abe", "Only");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String auditId = owner.queryForObject(
                "SELECT audit_id FROM polar_audit.audit_events LIMIT 1", String.class);

        assertThatThrownBy(() -> owner.update(
                "UPDATE polar_audit.audit_events SET action = 'EMPLOYEE_UPDATED' WHERE audit_id = ?::uuid",
                auditId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> owner.update(
                "DELETE FROM polar_audit.audit_events WHERE audit_id = ?::uuid", auditId))
                .hasMessageContaining("append-only");
    }

    @Test
    void eventsAreReturnedNewestFirst() {
        Session admin = registerAndLogin("audit-order");
        String employeeId = createEmployee(
                admin, "audit-order-" + admin.slug() + "@example.com", "Ola", "Order");
        updateEmploymentStatus(admin, employeeId, "INACTIVE");

        JsonNode page = auditEvents(admin, "entityId=" + employeeId + "&size=20");
        JsonNode content = page.get("content");
        assertThat(content.size()).isEqualTo(2);
        for (int index = 1; index < content.size(); index++) {
            assertThat(content.get(index - 1).get("occurredAt").asString())
                    .isGreaterThanOrEqualTo(content.get(index).get("occurredAt").asString());
        }
    }
}
