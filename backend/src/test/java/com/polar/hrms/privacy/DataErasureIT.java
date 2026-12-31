package com.polar.hrms.privacy;

import com.polar.hrms.lev.LeaveITSupport;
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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M10-03: erasure workflow with approval separation, legal hold and
 * anonymisation report. Execution is enabled only for this test context;
 * production default stays false per owner decision 4.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.privacy.erasure.execution-enabled=true")
@Testcontainers
class DataErasureIT extends LeaveITSupport {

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
    void approvedErasureAnonymisesPersonalFieldsAndPreservesRetainedRows() {
        Session admin = registerAndLogin("erase-full");
        String email = "erase-target-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Tara", "Target");
        String employeeId = findEmployeeId(admin, email);
        linkTenantUser(admin.tenantId(), email, employeeId);
        Session reviewer = createTenantUserWithRole(
                POSTGRES, admin, "reviewer-" + admin.slug() + "@example.com",
                "TENANT_ADMIN", "Rita", "Reviewer");

        createSensitiveProfile(admin, employee, employeeId, admin.slug());
        insertAttendanceNote(admin.tenantId(), employeeId);
        ResponseEntity<JsonNode> changeRequest = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/change-requests",
                Map.of("fieldName", "contactNumber",
                        "newValue", "+91 90000 33333",
                        "reason", "Private change reason Tara"),
                employee.token());
        assertThat(changeRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        createGeneratedLetter(admin, employeeId, "Private letter body Tara");

        // Re-verification coverage: photo file, optional holiday selection,
        // notification preference and an active session attached to the employee.
        JdbcTemplate seed = ownerJdbcTemplate(POSTGRES);
        seed.update("""
                INSERT INTO polar_sys.sys_files
                    (file_id, tenant_id, owner_type, owner_id, original_filename,
                     content_type, size_bytes, sha256, storage_key,
                     created_by, created_at, updated_by, updated_at)
                VALUES (gen_random_uuid(), ?, 'EMPLOYEE_PHOTO', ?, 'me.png', 'image/png',
                        4, repeat('a', 64), ?, ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                """, admin.tenantId(), UUID.fromString(employeeId),
                admin.tenantId() + "/erasure-photo", SYSTEM_ACTOR, SYSTEM_ACTOR);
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
                        "holidayName", "Erasure Optional",
                        "holidayType", "OPTIONAL"), admin.token());
        assertThat(holiday.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> selected = exchange(HttpMethod.POST,
                "/api/v1/attendance/holidays/"
                        + holiday.getBody().get("holidayId").asString() + "/select",
                null, employee.token());
        assertThat(selected.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> created = createErasureRequest(
                admin, Map.of("reason", "Data principal erasure request", "employeeId", employeeId));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = created.getBody().get("requestId").asString();
        assertThat(created.getBody().get("status").asString()).isEqualTo("REQUESTED");

        // Requester cannot approve their own request.
        ResponseEntity<JsonNode> selfApproval = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/approve",
                Map.of("remarks", "self"), admin.token());
        assertThat(selfApproval.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfApproval.getBody().get("code").asString())
                .isEqualTo("SELF_APPROVAL_FORBIDDEN");

        // Employee lacks PRIVACY_ERASURE_MANAGE.
        ResponseEntity<JsonNode> employeeApprove = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/approve",
                Map.of(), employee.token());
        assertThat(employeeApprove.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Cannot execute before approval.
        ResponseEntity<JsonNode> earlyExecute = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/execute",
                null, reviewer.token());
        assertThat(earlyExecute.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(earlyExecute.getBody().get("code").asString())
                .isEqualTo("ERASURE_NOT_APPROVED");

        ResponseEntity<JsonNode> approved = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/approve",
                Map.of("remarks", "Verified and approved"), reviewer.token());
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.getBody().get("decisions").size()).isEqualTo(1);

        // Dry-run reports the plan without changing personal fields.
        ResponseEntity<JsonNode> dryRun = exchange(HttpMethod.GET,
                "/api/v1/privacy/erasure-requests/" + requestId + "/dry-run",
                null, reviewer.token());
        assertThat(dryRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("employeeProfiles").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("addresses").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("customFields").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("onboardingTasks").asInt())
                .isGreaterThanOrEqualTo(4);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("employeeChangeRequests").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("employeeLetters").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("photoFiles").asInt())
                .isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan")
                .get("optionalHolidaySelections").asInt()).isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan")
                .get("notificationPreferences").asInt()).isEqualTo(1);
        assertThat(dryRun.getBody().get("anonymisationPlan").get("sessionsRevoked").asInt())
                .isGreaterThanOrEqualTo(1);
        assertThat(dryRun.getBody().get("retainedExceptions").size()).isGreaterThanOrEqualTo(4);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject(
                "SELECT first_name FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, UUID.fromString(employeeId))).isEqualTo("Tara");

        ResponseEntity<JsonNode> executed = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/execute",
                null, reviewer.token());
        assertThat(executed.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode result = executed.getBody();
        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.get("completionReport").get("certificateId").asString())
                .isEqualTo(requestId);
        assertThat(result.get("completionReport").get("anonymised")
                .get("employeeProfiles").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("addresses").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("customFields").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("documents").asInt()).isEqualTo(2);
        assertThat(result.get("completionReport").get("anonymised")
                .get("documentFiles").asInt()).isEqualTo(2);
        assertThat(result.get("completionReport").get("anonymised")
                .get("onboardingTasks").asInt()).isGreaterThanOrEqualTo(4);
        assertThat(result.get("completionReport").get("anonymised")
                .get("employeeChangeRequests").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("employeeLetters").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("photoFiles").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("optionalHolidaySelections").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("notificationPreferences").asInt()).isEqualTo(1);
        assertThat(result.get("completionReport").get("anonymised")
                .get("sessionsRevoked").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(result.get("completionReport").get("retainedExceptions")
                .get("statutoryIds").asInt()).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_PHOTO'
                  AND owner_id = ? AND is_deleted = TRUE
                  AND original_filename = '[REDACTED]'
                """, Integer.class, admin.tenantId(), UUID.fromString(employeeId))).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_att.att_optional_holiday_selections
                WHERE tenant_id = ? AND employee_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(employeeId))).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_preferences
                WHERE tenant_id = ? AND user_id = ?
                """, Integer.class, admin.tenantId(), employeeUserId)).isZero();
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_auth.auth_refresh_tokens
                WHERE tenant_id = ? AND tenant_user_id = ? AND revoked_at IS NULL
                """, Integer.class, admin.tenantId(), employeeUserId)).isZero();

        Map<String, Object> profile = owner.queryForMap("""
                SELECT first_name, middle_name, last_name, official_email, personal_email,
                       contact_number, date_of_birth, qualification
                FROM polar_emp.emp_employees WHERE employee_id = ?
                """, UUID.fromString(employeeId));
        assertThat(profile.get("first_name")).isEqualTo("Erased");
        assertThat(profile.get("last_name")).isEqualTo("Employee");
        assertThat((String) profile.get("official_email")).startsWith("erased-");
        assertThat((String) profile.get("official_email")).endsWith("@erased.invalid");
        assertThat(profile.get("personal_email")).isNull();
        assertThat(profile.get("contact_number")).isNull();
        assertThat(profile.get("date_of_birth")).isNull();
        assertThat(profile.get("qualification")).isNull();

        assertThat(owner.queryForObject("""
                SELECT city FROM polar_emp.emp_employee_addresses
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT contact_value FROM polar_emp.emp_employee_contacts
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT v.value FROM polar_emp.emp_employee_custom_values v
                JOIN polar_org.org_custom_field_definitions d
                  ON d.tenant_id = v.tenant_id AND d.custom_field_id = v.custom_field_id
                WHERE v.tenant_id = ? AND v.employee_id = ? AND d.field_key = 'PERSONAL_ALIAS'
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_emp.emp_employee_documents
                WHERE tenant_id = ? AND employee_id = ? AND document_name = '[REDACTED]'
                """, Integer.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo(2);
        assertThat(owner.queryForObject("""
                SELECT title FROM polar_emp.emp_onboarding_tasks
                WHERE tenant_id = ? AND employee_id = ? LIMIT 1
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT new_value FROM polar_emp.emp_employee_change_requests
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT rendered_body FROM polar_emp.emp_employee_letters
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT remarks FROM polar_att.att_records
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");
        assertThat(owner.queryForObject("""
                SELECT reason FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("[REDACTED]");

        // Statutory and bank rows stay for payroll retention with masked values.
        assertThat(owner.queryForObject("""
                SELECT masked_value FROM polar_emp.emp_employee_statutory_ids
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("ABCD****234F");
        assertThat(owner.queryForObject("""
                SELECT account_number_masked FROM polar_emp.emp_employee_bank_accounts
                WHERE tenant_id = ? AND employee_id = ?
                """, String.class, admin.tenantId(), UUID.fromString(employeeId)))
                .isEqualTo("****9012");

        Integer requestedAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ERASURE_REQUESTED' AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(requestId));
        Boolean approvedAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ERASURE_APPROVED' AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(requestId));
        Boolean completedAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ERASURE_COMPLETED' AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(requestedAudit).isEqualTo(1);
        assertThat(approvedAudit).isTrue();
        assertThat(completedAudit).isTrue();

        ResponseEntity<JsonNode> crossTenant = exchange(HttpMethod.GET,
                "/api/v1/privacy/erasure-requests/" + requestId, null,
                registerAndLogin("erase-other").token());
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void legalHoldBlocksExecutionAndSelfRequestCanBeRejected() {
        Session admin = registerAndLogin("erase-hold");
        String email = "erase-hold-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, email, "EMPLOYEE", "Hana", "Hold");
        String employeeId = findEmployeeId(admin, email);
        linkTenantUser(admin.tenantId(), email, employeeId);
        Session reviewer = createTenantUserWithRole(
                POSTGRES, admin, "hold-reviewer-" + admin.slug() + "@example.com",
                "TENANT_ADMIN", "Ravi", "Reviewer");

        ResponseEntity<JsonNode> selfRequest = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests",
                Map.of("reason", "Please erase my data"), employee.token());
        assertThat(selfRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = selfRequest.getBody().get("requestId").asString();
        assertThat(selfRequest.getBody().get("requestedForSelf").asBoolean()).isTrue();

        ResponseEntity<JsonNode> employeeList = exchange(HttpMethod.GET,
                "/api/v1/privacy/erasure-requests", null, employee.token());
        assertThat(employeeList.getBody().size()).isEqualTo(1);

        ResponseEntity<JsonNode> legalHold = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/approve",
                Map.of("remarks", "Hold pending litigation",
                        "legalHold", true,
                        "legalHoldReason", "Ongoing litigation hold"),
                reviewer.token());
        assertThat(legalHold.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(legalHold.getBody().get("legalHold").asBoolean()).isTrue();

        ResponseEntity<JsonNode> blocked = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/execute",
                null, reviewer.token());
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blocked.getBody().get("code").asString()).isEqualTo("LEGAL_HOLD_ACTIVE");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject(
                "SELECT first_name FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, UUID.fromString(employeeId))).isEqualTo("Hana");

        ResponseEntity<JsonNode> rejected = exchange(HttpMethod.POST,
                "/api/v1/privacy/erasure-requests/" + requestId + "/reject",
                Map.of("remarks", "Legal retention exception applies"), reviewer.token());
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("status").asString()).isEqualTo("REJECTED");
        Boolean rejectedAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ERASURE_REJECTED' AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(requestId));
        assertThat(rejectedAudit).isTrue();
    }

    private ResponseEntity<JsonNode> createErasureRequest(Session session, Map<String, Object> body) {
        return exchange(HttpMethod.POST, "/api/v1/privacy/erasure-requests", body, session.token());
    }

    private void createSensitiveProfile(
            Session admin, Session employee, String employeeId, String slug) {
        ResponseEntity<JsonNode> field = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "PERSONAL_ALIAS", "label", "Personal alias",
                        "fieldType", "TEXT", "required", false, "sortOrder", 1),
                admin.token());
        assertThat(field.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> updateBody = new HashMap<>();
        updateBody.put("firstName", "Tara");
        updateBody.put("lastName", "Target");
        updateBody.put("officialEmail", employee.email());
        updateBody.put("dateOfJoining", java.time.LocalDate.now().toString());
        updateBody.put("contactNumber", "+91 90000 00000");
        updateBody.put("customFields", Map.of("PERSONAL_ALIAS", "Tara private alias"));
        ResponseEntity<JsonNode> updated = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId, updateBody, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> address = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/addresses",
                Map.of("addressType", "CURRENT",
                        "addressLine1", "12 MG Road",
                        "city", "Hyderabad",
                        "state", "Telangana",
                        "pinCode", "500001",
                        "country", "IN"), admin.token());
        assertThat(address.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> contact = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/contacts",
                Map.of("contactType", "EMERGENCY",
                        "contactValue", "+91 90000 11111",
                        "contactName", "Emergency Contact",
                        "relationship", "Sibling"), admin.token());
        assertThat(contact.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> document = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/documents",
                Map.of("documentType", "CONTRACT",
                        "documentName", "Employment Contract",
                        "documentUrl", "https://files.example.com/contract.pdf"), admin.token());
        assertThat(document.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String documentId = document.getBody().get("employeeDocumentId").asString();
        org.springframework.core.io.ByteArrayResource resource =
                new org.springframework.core.io.ByteArrayResource(
                        "%PDF-1.4 contract".getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
                    @Override
                    public String getFilename() {
                        return "contract.pdf";
                    }
                };
        org.springframework.http.HttpHeaders partHeaders = new org.springframework.http.HttpHeaders();
        partHeaders.setContentType(org.springframework.http.MediaType.APPLICATION_PDF);
        org.springframework.util.MultiValueMap<String, Object> multipart =
                new org.springframework.util.LinkedMultiValueMap<>();
        multipart.add("file", new org.springframework.http.HttpEntity<>(resource, partHeaders));
        org.springframework.http.HttpHeaders uploadHeaders = new org.springframework.http.HttpHeaders();
        uploadHeaders.setContentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA);
        uploadHeaders.setBearerAuth(admin.token());
        ResponseEntity<JsonNode> uploaded = restTemplate.exchange(
                "/api/v1/employees/" + employeeId + "/documents/" + documentId + "/file",
                HttpMethod.POST,
                new org.springframework.http.HttpEntity<>(multipart, uploadHeaders),
                JsonNode.class);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> statutory = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/statutory-ids",
                Map.of("idType", "PAN", "idValue", "ABCDE1234F"), admin.token());
        assertThat(statutory.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> bank = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/bank-accounts",
                Map.of("accountHolderName", "Tara Target",
                        "accountNumber", "123456789012",
                        "ifsc", "HDFC0001234",
                        "bankName", "HDFC Bank",
                        "accountType", "SAVINGS",
                        "primary", true), admin.token());
        assertThat(bank.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Map<String, Object> leaveBody = new HashMap<>();
        leaveBody.put("leaveTypeId", createLeaveType(admin, "EL", "Erasure Leave", true)
                .get("leaveTypeId").asString());
        leaveBody.put("startDate", java.time.LocalDate.now().plusDays(1).toString());
        leaveBody.put("endDate", java.time.LocalDate.now().plusDays(1).toString());
        leaveBody.put("halfDay", false);
        leaveBody.put("reason", "Private medical reason for erasure test");
        ResponseEntity<JsonNode> leave = exchange(HttpMethod.POST,
                "/api/v1/leave/requests", leaveBody, employee.token());
        // A missing policy can reject the request; only require a stored row when accepted.
        if (leave.getStatusCode() != HttpStatus.CREATED && leave.getStatusCode() != HttpStatus.OK) {
            ownerJdbcTemplate(POSTGRES).update("""
                    INSERT INTO polar_lev.lev_leave_requests
                        (tenant_id, employee_id, leave_type_id, start_date, end_date,
                         total_days, reason, created_by, updated_by)
                    VALUES (?, ?, ?, CURRENT_DATE, CURRENT_DATE, 1, ?, ?, ?)
                    """, admin.tenantId(), UUID.fromString(employeeId),
                    UUID.fromString(leaveBody.get("leaveTypeId").toString()),
                    "Private medical reason for erasure test",
                    admin.tenantId(), admin.tenantId());
        }
    }

    private void createGeneratedLetter(Session admin, String employeeId, String body) {
        ResponseEntity<JsonNode> template = exchange(HttpMethod.POST,
                "/api/v1/org/letter-templates",
                Map.of("name", "Erasure letter", "letterType", "GENERAL",
                        "subject", "Personal letter", "bodyTemplate", body,
                        "active", true), admin.token());
        assertThat(template.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> letter = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/letters",
                Map.of("templateId", template.getBody().get("templateId").asString(),
                        "title", "Personal Letter"), admin.token());
        assertThat(letter.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private void insertAttendanceNote(UUID tenantId, String employeeId) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID system = UUID.fromString("00000000-0000-0000-0000-000000000000");
        owner.update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status, remarks,
                     created_by, updated_by)
                VALUES (?, ?, CURRENT_DATE, 'NOT_MARKED', 'Sensitive attendance note', ?, ?)
                """, tenantId, UUID.fromString(employeeId), system, system);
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
}
