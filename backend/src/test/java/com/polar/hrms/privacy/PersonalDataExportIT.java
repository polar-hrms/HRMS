package com.polar.hrms.privacy;

import com.polar.hrms.att.AttendanceITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M10-02: personal-data access/export package.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PersonalDataExportIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void selfExportContainsOwnMaskedDataIsAuditedAndExpires() {
        Session admin = registerAndLogin("pde-self");
        String email = "pde-self-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Export", "Self");
        String employeeId = findEmployeeId(admin, email);
        linkTenantUser(admin.tenantId(), email, employeeId);
        exchange(HttpMethod.POST, "/api/v1/privacy/notice/accept", null, employee.token());
        createBankAccount(admin, employeeId);
        createCustomFieldValue(admin, employeeId, email, "Riya");
        ResponseEntity<JsonNode> changeRequest = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "contactNumber",
                        "newValue", "+91 90000 22222",
                        "reason", "Private change reason Riya"),
                employee.token());
        assertThat(changeRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createGeneratedLetter(admin, employeeId, "Private letter body Riya");
        createEmployee(admin, "other-" + admin.slug() + "@example.com", "Other", "Person");

        // Re-verification coverage: photo metadata, optional holiday selection
        // and notification preference are part of the self export.
        JdbcTemplate seed = ownerJdbcTemplate(POSTGRES);
        seed.update("""
                INSERT INTO polar_sys.sys_files
                    (file_id, tenant_id, owner_type, owner_id, original_filename,
                     content_type, size_bytes, sha256, storage_key,
                     created_by, created_at, updated_by, updated_at)
                VALUES (gen_random_uuid(), ?, 'EMPLOYEE_PHOTO', ?, 'me.png', 'image/png',
                        4, repeat('a', 64), ?, ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                """, admin.tenantId(), UUID.fromString(employeeId),
                admin.tenantId() + "/export-photo", SYSTEM_ACTOR, SYSTEM_ACTOR);
        UUID employeeUserId = seed.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND lower(email) = lower(?)
                """, UUID.class, admin.tenantId(), email);
        seed.update("""
                INSERT INTO polar_notif.notif_preferences
                    (tenant_id, user_id, category, channel, enabled, created_by, updated_by)
                VALUES (?, ?, 'LEAVE', 'EMAIL', FALSE, ?, ?)
                """, admin.tenantId(), employeeUserId, SYSTEM_ACTOR, SYSTEM_ACTOR);
        ResponseEntity<JsonNode> holiday = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays", Map.of(
                        "holidayDate", java.time.LocalDate.now().plusDays(30).toString(),
                        "holidayName", "Export Optional",
                        "holidayType", "OPTIONAL"), admin.token());
        assertThat(holiday.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> selected = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/"
                        + holiday.getBody().get("holidayId").asString() + "/select",
                null, employee.token());
        assertThat(selected.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/me/data-export?format=JSON", null, employee.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = created.getBody();
        assertThat(body.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(body.get("requestedForSelf").asBoolean()).isTrue();
        assertThat(body.get("format").asString()).isEqualTo("JSON");
        assertThat(body.get("expiresAt").asString()).isNotBlank();
        String requestId = body.get("requestId").asString();
        assertThat(body.get("downloadUrl").asString())
                .isEqualTo("/api/v1/me/data-export/" + requestId + "/download");

        ResponseEntity<JsonNode> downloaded = restTemplate.exchange(
                "/api/v1/me/data-export/" + requestId + "/download",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(employee.token())),
                JsonNode.class);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getHeaders().getContentType())
                .isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(downloaded.getHeaders().getContentDisposition().getFilename())
                .endsWith(".json");
        JsonNode sections = downloaded.getBody().get("sections");
        assertThat(sections.get("profile").get(0).get("officialEmail").asString())
                .isEqualTo(email);
        assertThat(sections.get("profile").get(0).get("employeeId").asString())
                .isEqualTo(employeeId);
        assertThat(sections.get("attendance").isArray()).isTrue();
        assertThat(sections.get("leaveRequests").isArray()).isTrue();
        assertThat(sections.get("bankAccounts").get(0).get("maskedAccountNumber").asString())
                .isEqualTo("****9012");
        assertThat(sections.get("customFields").size()).isEqualTo(1);
        assertThat(sections.get("customFields").get(0).get("fieldKey").asString())
                .isEqualTo("PERSONAL_ALIAS");
        assertThat(sections.get("customFields").get(0).get("value").asString())
                .isEqualTo("Riya");
        assertThat(sections.get("onboardingTasks").size()).isGreaterThanOrEqualTo(4);
        assertThat(sections.get("changeRequests").size()).isEqualTo(1);
        assertThat(sections.get("changeRequests").get(0).get("reason").asString())
                .isEqualTo("Private change reason Riya");
        assertThat(sections.get("letters").size()).isEqualTo(1);
        assertThat(sections.get("letters").get(0).get("renderedBody").asString())
                .contains("Private letter body Riya");
        assertThat(sections.get("documents").size()).isEqualTo(1);
        assertThat(sections.get("documents").get(0).get("fileName").asString())
                .isNotBlank();
        assertThat(sections.get("consentRecords").size()).isGreaterThanOrEqualTo(2);
        assertThat(sections.get("auditTrailReferences").isArray()).isTrue();
        assertThat(sections.get("photoFiles").size()).isEqualTo(1);
        assertThat(sections.get("photoFiles").get(0).get("fileName").asString())
                .isEqualTo("me.png");
        assertThat(sections.get("optionalHolidaySelections").size()).isEqualTo(1);
        assertThat(sections.get("optionalHolidaySelections").get(0)
                .get("holidayName").asString()).isEqualTo("Export Optional");
        assertThat(sections.get("notificationPreferences").size()).isEqualTo(1);
        assertThat(sections.get("notificationPreferences").get(0)
                .get("category").asString()).isEqualTo("LEAVE");
        assertThat(sections.get("sessions").size()).isGreaterThanOrEqualTo(1);
        assertThat(sections.get("leaveLedger").isArray()).isTrue();
        assertThat(sections.get("reportSchedules").isArray()).isTrue();
        String payload = sections.toString();
        assertThat(payload).doesNotContain("123456789012");
        assertThat(payload).doesNotContain("other-" + admin.slug());

        // CSV download converts the same package and audits the download.
        ResponseEntity<String> csv = restTemplate.exchange(
                "/api/v1/me/data-export/" + requestId + "/download?format=CSV",
                HttpMethod.GET,
                new HttpEntity<>(headers(employee.token())),
                String.class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).startsWith("text/csv");
        assertThat(csv.getBody()).contains("path,value");
        assertThat(csv.getBody()).contains("profile[0].officialEmail," + email);
        assertThat(csv.getBody()).contains("bankAccounts[0].maskedAccountNumber,****9012");
        assertThat(csv.getBody()).contains("customFields[0].value,Riya");
        assertThat(csv.getBody()).contains("letters[0].renderedBody");
        assertThat(csv.getBody()).contains("changeRequests[0].reason,Private change reason Riya");
        assertThat(csv.getBody()).contains("onboardingTasks[0].title");
        assertThat(csv.getBody()).doesNotContain("123456789012");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer requested = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PERSONAL_DATA_EXPORT_REQUESTED'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(requested).isEqualTo(1);
        Integer completed = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PERSONAL_DATA_EXPORT_COMPLETED'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(completed).isEqualTo(1);
        Integer downloadAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PERSONAL_DATA_EXPORT_DOWNLOADED'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(downloadAudit).isEqualTo(2);
        Integer notifications = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'PERSONAL_DATA_EXPORT_READY'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(notifications).isEqualTo(1);

        // Expired packages return 410 and do not increment the download count.
        owner.update("""
                UPDATE polar_priv.priv_data_exports
                SET expires_at = CURRENT_TIMESTAMP - interval '1 hour'
                WHERE export_request_id = ?
                """, UUID.fromString(requestId));
        ResponseEntity<JsonNode> expired = exchange(
                HttpMethod.GET, "/api/v1/me/data-export/" + requestId + "/download",
                null, employee.token());
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(expired.getBody().get("code").asString()).isEqualTo("EXPORT_EXPIRED");
        Integer stillTwo = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'PERSONAL_DATA_EXPORT_DOWNLOADED'
                  AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(stillTwo).isEqualTo(2);
    }

    @Test
    void hrExportIsScopedAndCrossTenantDenied() {
        Session admin = registerAndLogin("pde-hr");
        String email = "pde-hr-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Export", "Target");
        String employeeId = findEmployeeId(admin, email);
        linkTenantUser(admin.tenantId(), email, employeeId);
        createBankAccount(admin, employeeId);
        createEmployee(admin, "second-" + admin.slug() + "@example.com", "Second", "Person");

        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/data-export?format=CSV",
                null, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode export = created.getBody();
        String requestId = export.get("requestId").asString();
        assertThat(export.get("requestedForSelf").asBoolean()).isFalse();
        assertThat(export.get("downloadUrl").asString()).contains(
                "/api/v1/employees/" + employeeId + "/data-export/" + requestId + "/download");

        ResponseEntity<String> csv = restTemplate.exchange(
                "/api/v1/employees/" + employeeId + "/data-export/" + requestId + "/download",
                HttpMethod.GET,
                new HttpEntity<>(headers(admin.token())),
                String.class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).startsWith("text/csv");
        assertThat(csv.getBody()).contains("profile[0].officialEmail," + email);
        assertThat(csv.getBody()).contains("bankAccounts[0].maskedAccountNumber,****9012");
        assertThat(csv.getBody()).doesNotContain("123456789012");
        assertThat(csv.getBody()).doesNotContain("second-" + admin.slug());

        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/data-export/" + requestId,
                null, admin.token());
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(status.getBody().get("downloadCount").asInt()).isEqualTo(1);
        assertThat(status.getBody().get("downloadedAt").isNull()).isFalse();

        // Employee role has no EMPLOYEE_READ, so the HR route is forbidden.
        ResponseEntity<JsonNode> forbidden = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/data-export", null, employee.token());
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Another tenant cannot create, read or download tenant A's export.
        Session other = registerAndLogin("pde-other");
        ResponseEntity<JsonNode> crossCreate = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/data-export", null, other.token());
        assertThat(crossCreate.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> crossRead = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/data-export/" + requestId,
                null, other.token());
        assertThat(crossRead.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> crossSelfRead = exchange(HttpMethod.GET,
                "/api/v1/me/data-export/" + requestId, null, other.token());
        assertThat(crossSelfRead.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Tenant B runtime context sees no tenant A export rows.
        Integer visibleToOther = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM polar_priv.priv_data_exports
                WHERE export_request_id = ?
                """, Integer.class, UUID.fromString(requestId));
        assertThat(visibleToOther).isZero();
    }

    private void linkTenantUser(UUID tenantId, String email, String employeeId) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID userId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, tenantId, email);
        owner.update("UPDATE polar_emp.emp_employees SET tenant_user_id = ? WHERE employee_id = ?",
                userId, UUID.fromString(employeeId));
    }

    private void createCustomFieldValue(
            Session admin, String employeeId, String email, String value) {
        ResponseEntity<JsonNode> field = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "PERSONAL_ALIAS", "label", "Personal alias",
                        "fieldType", "TEXT", "required", false, "sortOrder", 1),
                admin.token());
        assertThat(field.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Export");
        body.put("lastName", "Self");
        body.put("officialEmail", email);
        body.put("dateOfJoining", LocalDate.now().toString());
        body.put("contactNumber", "+91 90000 00000");
        body.put("customFields", Map.of("PERSONAL_ALIAS", value));
        ResponseEntity<JsonNode> updated = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId, body, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void createGeneratedLetter(Session admin, String employeeId, String body) {
        ResponseEntity<JsonNode> template = exchange(HttpMethod.POST,
                "/api/v1/org/letter-templates",
                Map.of("name", "Export letter", "letterType", "GENERAL",
                        "subject", "Personal letter", "bodyTemplate", body,
                        "active", true), admin.token());
        assertThat(template.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> letter = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters",
                Map.of("templateId", template.getBody().get("templateId").asString(),
                        "title", "Personal Letter"), admin.token());
        assertThat(letter.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private void createBankAccount(Session admin, String employeeId) {
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/bank-accounts",
                Map.of("accountHolderName", "Export Target",
                        "accountNumber", "123456789012",
                        "ifsc", "HDFC0001234",
                        "bankName", "HDFC Bank",
                        "accountType", "SAVINGS",
                        "primary", true), admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private org.springframework.http.HttpHeaders headers(String token) {
        org.springframework.http.HttpHeaders headers = jsonHeaders(token);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN));
        return headers;
    }
}
