package com.polar.hrms.privacy;

import com.polar.hrms.att.AttendanceITSupport;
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
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * GAP-M10-01: privacy notice versions and append-only consent capture.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PrivacyNoticeConsentIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void platformNoticeIsVisibleAndAcceptanceIsRecordedWithAudit() {
        Session admin = registerAndLogin("privacy-basic");

        ResponseEntity<JsonNode> notice = exchange(
                HttpMethod.GET, "/api/v1/privacy/notice", null, admin.token());
        assertThat(notice.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(notice.getBody().get("version").asString()).isEqualTo("2026-01");
        assertThat(notice.getBody().get("tenantSpecific").asBoolean()).isFalse();
        assertThat(notice.getBody().get("current").asBoolean()).isTrue();
        assertThat(notice.getBody().get("accepted").asBoolean()).isFalse();
        assertThat(notice.getBody().get("title").asString()).contains("Privacy Notice");

        ResponseEntity<JsonNode> accepted = exchange(
                HttpMethod.POST, "/api/v1/privacy/notice/accept", null, admin.token());
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accepted.getBody().get("accepted").asBoolean()).isTrue();
        assertThat(accepted.getBody().get("optionalSensitiveWithdrawn").asBoolean()).isFalse();

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET, "/api/v1/privacy/consent/history", null, admin.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody().size()).isEqualTo(2);
        boolean sawCore = false;
        boolean sawOptional = false;
        for (JsonNode record : history.getBody()) {
            assertThat(record.get("action").asString()).isEqualTo("ACCEPTED");
            assertThat(record.get("noticeVersion").asString()).isEqualTo("2026-01");
            assertThat(record.get("ipAddress").asString()).isNotBlank();
            assertThat(record.get("userAgent").asString()).isNotBlank();
            if ("CORE_HR".equals(record.get("purpose").asString())) {
                sawCore = true;
            }
            if ("OPTIONAL_SENSITIVE_DATA".equals(record.get("purpose").asString())) {
                sawOptional = true;
            }
        }
        assertThat(sawCore).isTrue();
        assertThat(sawOptional).isTrue();

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer auditCount = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PRIVACY_NOTICE_ACCEPTED'
                """, Integer.class, admin.tenantId());
        assertThat(auditCount).isEqualTo(1);

        // Append-only: even the owner connection cannot update or delete a record.
        assertThatThrownBy(() -> owner.update("""
                UPDATE polar_priv.priv_consent_records
                SET action = 'WITHDRAWN'
                WHERE tenant_id = ?
                """, admin.tenantId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> owner.update("""
                DELETE FROM polar_priv.priv_consent_records
                WHERE tenant_id = ?
                """, admin.tenantId())).isInstanceOf(RuntimeException.class);
    }

    @Test
    void tenantPublishCreatesNewVersionRequiresReacceptanceAndNotifiesUsers() {
        Session admin = registerAndLogin("privacy-version");
        assertThat(exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null,
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> publish = Map.of(
                "version", "2026-02",
                "title", "Tenant Privacy Notice 2026-02",
                "content", "Tenant-specific notice content for the new version.",
                "purposeSummary", "Core HR and optional payroll processing.");
        ResponseEntity<JsonNode> published = exchange(
                HttpMethod.POST, "/api/v1/privacy/notices", publish, admin.token());
        assertThat(published.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(published.getBody().get("version").asString()).isEqualTo("2026-02");
        assertThat(published.getBody().get("tenantSpecific").asBoolean()).isTrue();

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST, "/api/v1/privacy/notices", publish, admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("PRIVACY_NOTICE_VERSION_EXISTS");

        ResponseEntity<JsonNode> notice = exchange(
                HttpMethod.GET, "/api/v1/privacy/notice", null, admin.token());
        assertThat(notice.getBody().get("version").asString()).isEqualTo("2026-02");
        assertThat(notice.getBody().get("tenantSpecific").asBoolean()).isTrue();
        assertThat(notice.getBody().get("accepted").asBoolean()).isFalse();

        ResponseEntity<JsonNode> catalog = exchange(
                HttpMethod.GET, "/api/v1/privacy/notices", null, admin.token());
        assertThat(catalog.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(catalog.getBody().get("platformDefaultVersion").asString())
                .isEqualTo("2026-01");
        assertThat(catalog.getBody().get("effectiveVersion").asString()).isEqualTo("2026-02");
        assertThat(catalog.getBody().get("tenantOverride").asBoolean()).isTrue();
        assertThat(catalog.getBody().get("notices").size()).isEqualTo(2);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer notifications = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'PRIVACY_NOTICE_PUBLISHED'
                """, Integer.class, admin.tenantId());
        assertThat(notifications).isEqualTo(1);
        Integer auditCount = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PRIVACY_NOTICE_PUBLISHED'
                """, Integer.class, admin.tenantId());
        assertThat(auditCount).isEqualTo(1);

        // Accepting the new version makes the current notice accepted.
        ResponseEntity<JsonNode> accepted = exchange(
                HttpMethod.POST, "/api/v1/privacy/notice/accept", null, admin.token());
        assertThat(accepted.getBody().get("accepted").asBoolean()).isTrue();
        assertThat(accepted.getBody().get("version").asString()).isEqualTo("2026-02");

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET, "/api/v1/privacy/consent/history", null, admin.token());
        assertThat(history.getBody().size()).isEqualTo(4);
    }

    @Test
    void optionalConsentCanBeWithdrawnButCoreConsentCannot() {
        Session admin = registerAndLogin("privacy-withdraw");
        exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null, admin.token());

        ResponseEntity<JsonNode> heart = exchange(
                HttpMethod.POST, "/api/v1/privacy/consent/withdraw",
                Map.of("purpose", "CORE_HR"), admin.token());
        assertThat(heart.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(heart.getBody().get("code").asString())
                .isEqualTo("CORE_PURPOSE_REQUIRED");

        ResponseEntity<JsonNode> invalid = exchange(
                HttpMethod.POST, "/api/v1/privacy/consent/withdraw",
                Map.of("purpose", "MARKETING"), admin.token());
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalid.getBody().get("code").asString())
                .isEqualTo("INVALID_CONSENT_PURPOSE");

        ResponseEntity<JsonNode> withdrawn = exchange(
                HttpMethod.POST, "/api/v1/privacy/consent/withdraw",
                Map.of("purpose", "OPTIONAL_SENSITIVE_DATA"), admin.token());
        assertThat(withdrawn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(withdrawn.getBody().get("purpose").asString())
                .isEqualTo("OPTIONAL_SENSITIVE_DATA");
        assertThat(withdrawn.getBody().get("action").asString()).isEqualTo("WITHDRAWN");

        ResponseEntity<JsonNode> notice = exchange(
                HttpMethod.GET, "/api/v1/privacy/notice", null, admin.token());
        assertThat(notice.getBody().get("accepted").asBoolean()).isTrue();
        assertThat(notice.getBody().get("optionalSensitiveWithdrawn").asBoolean()).isTrue();

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET, "/api/v1/privacy/consent/history", null, admin.token());
        assertThat(history.getBody().get(0).get("action").asString()).isEqualTo("WITHDRAWN");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer auditCount = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PRIVACY_NOTICE_WITHDRAWN'
                """, Integer.class, admin.tenantId());
        assertThat(auditCount).isEqualTo(1);
    }

    @Test
    void withdrawnOptionalConsentBlocksSensitiveBankProcessing() {
        Session admin = registerAndLogin("privacy-bank");
        String employeeEmail = "privacy-bank-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Bela", "Bank");
        String employeeId = findEmployeeId(admin, employeeEmail);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID employeeUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, admin.tenantId(), employeeEmail);
        owner.update(
                "UPDATE polar_emp.emp_employees SET tenant_user_id = ? WHERE employee_id = ?",
                employeeUserId, UUID.fromString(employeeId));
        exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null, employee.token());
        ResponseEntity<JsonNode> withdrawn = exchange(
                HttpMethod.POST, "/api/v1/privacy/consent/withdraw",
                Map.of("purpose", "OPTIONAL_SENSITIVE_DATA"), employee.token());
        assertThat(withdrawn.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> bank = Map.of(
                "accountHolderName", "Bela Bank",
                "accountNumber", "123456789012",
                "ifsc", "HDFC0001234",
                "bankName", "HDFC Bank",
                "accountType", "SAVINGS",
                "primary", true);
        ResponseEntity<JsonNode> blocked = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/bank-accounts",
                bank, admin.token());
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blocked.getBody().get("code").asString())
                .isEqualTo("OPTIONAL_CONSENT_WITHDRAWN");

        exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null, employee.token());
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/bank-accounts",
                bank, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void consentAndNoticeVersionsAreIsolatedAcrossTenantsAndUsers() {
        Session adminA = registerAndLogin("privacy-iso-a");
        Session adminB = registerAndLogin("privacy-iso-b");

        ResponseEntity<JsonNode> publishedA = exchange(
                HttpMethod.POST, "/api/v1/privacy/notices",
                Map.of("version", "2026-03",
                        "title", "Tenant A Notice",
                        "content", "Only Tenant A should see this notice.",
                        "purposeSummary", "Tenant A processing."),
                adminA.token());
        assertThat(publishedA.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String noticeAId = publishedA.getBody().get("noticeId").asString();

        ResponseEntity<JsonNode> noticeB = exchange(
                HttpMethod.GET, "/api/v1/privacy/notice", null, adminB.token());
        assertThat(noticeB.getBody().get("version").asString()).isEqualTo("2026-01");
        assertThat(noticeB.getBody().get("tenantSpecific").asBoolean()).isFalse();

        ResponseEntity<JsonNode> catalogB = exchange(
                HttpMethod.GET, "/api/v1/privacy/notices", null, adminB.token());
        assertThat(catalogB.getBody().get("notices").size()).isEqualTo(1);
        assertThat(catalogB.getBody().get("effectiveVersion").asString()).isEqualTo("2026-01");
        for (JsonNode item : catalogB.getBody().get("notices")) {
            assertThat(item.get("noticeId").asString()).isNotEqualTo(noticeAId);
        }

        // Tenant B can publish the same version string independently.
        ResponseEntity<JsonNode> publishedB = exchange(
                HttpMethod.POST, "/api/v1/privacy/notices",
                Map.of("version", "2026-03",
                        "title", "Tenant B Notice",
                        "content", "Only Tenant B should see this notice.",
                        "purposeSummary", "Tenant B processing."),
                adminB.token());
        assertThat(publishedB.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Acceptances are per user and per tenant.
        exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null, adminA.token());
        Session employeeA = createTenantUserWithRole(
                POSTGRES, adminA, "employee-a@example.com", "EMPLOYEE", "Emp", "A");
        ResponseEntity<JsonNode> employeeNotice = exchange(
                HttpMethod.GET, "/api/v1/privacy/notice", null, employeeA.token());
        assertThat(employeeNotice.getBody().get("version").asString()).isEqualTo("2026-03");
        assertThat(employeeNotice.getBody().get("accepted").asBoolean()).isFalse();
        ResponseEntity<JsonNode> employeeHistory = exchange(
                HttpMethod.GET, "/api/v1/privacy/consent/history", null, employeeA.token());
        assertThat(employeeHistory.getBody().size()).isZero();

        ResponseEntity<JsonNode> adminAHistory = exchange(
                HttpMethod.GET, "/api/v1/privacy/consent/history", null, adminA.token());
        assertThat(adminAHistory.getBody().size()).isEqualTo(2);

        // Direct RLS check through the runtime connection: tenant B context
        // sees no tenant A consent rows, while tenant A sees its own rows.
        Integer visibleToB = transactionCallback.executeInTenant(
                adminB.tenantId(), () -> jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM polar_priv.priv_consent_records",
                        Integer.class));
        assertThat(visibleToB).isZero();
        Integer visibleToA = transactionCallback.executeInTenant(
                adminA.tenantId(), () -> jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM polar_priv.priv_consent_records",
                        Integer.class));
        assertThat(visibleToA).isEqualTo(2);
        Integer crossRows = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_priv.priv_consent_records
                WHERE tenant_id = ? AND user_id IN (
                    SELECT tenant_user_id FROM polar_tenant.tenant_users
                    WHERE tenant_id = ?)
                """, Integer.class, adminB.tenantId(), adminA.tenantId());
        assertThat(crossRows).isZero();
    }
}
