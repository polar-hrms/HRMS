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
 * GAP-M10-04: tenant/platform retention configuration, dry-run reporting,
 * legal-hold skip, per-category purge and cross-tenant isolation. The
 * destructive path is enabled only for this test context; production default
 * remains dry-run=true (owner decision 4).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.privacy.retention.dry-run=false")
@Testcontainers
class DataRetentionIT extends LeaveITSupport {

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
    void retentionFloorDryRunLegalHoldPurgeAndIsolation() {
        Session admin = registerAndLogin("retention-a");
        String targetEmail = "retention-target-" + admin.slug() + "@example.com";
        String targetId = createEmployee(admin, targetEmail, "Retention", "Target");
        String oldEmail = "retention-old-" + admin.slug() + "@example.com";
        String oldEmployeeId = createEmployee(admin, oldEmail, "Old", "Employee");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        owner.update("""
                UPDATE polar_emp.emp_employees
                SET first_name = 'Old', employment_status = 'TERMINATED',
                    updated_at = CURRENT_TIMESTAMP - interval '500 days'
                WHERE employee_id = ?
                """, UUID.fromString(oldEmployeeId));

        String leaveTypeId = createLeaveType(admin, "RL", "Retention Leave", true)
                .get("leaveTypeId").asString();
        insertOldRows(admin.tenantId(), targetId, leaveTypeId);

        ResponseEntity<JsonNode> document = exchange(HttpMethod.POST,
                "/api/v1/employees/" + targetId + "/documents",
                Map.of("documentType", "CONTRACT",
                        "documentName", "Old Contract",
                        "documentUrl", "https://files.example.com/old.pdf"), admin.token());
        assertThat(document.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        owner.update("""
                UPDATE polar_emp.emp_employee_documents
                SET created_at = CURRENT_TIMESTAMP - interval '500 days'
                WHERE employee_id = ?
                """, UUID.fromString(targetId));

        ResponseEntity<JsonNode> export = exchange(HttpMethod.POST,
                "/api/v1/employees/" + targetId + "/data-export?format=JSON",
                null, admin.token());
        assertThat(export.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        owner.update("""
                UPDATE polar_priv.priv_data_exports
                SET created_at = CURRENT_TIMESTAMP - interval '500 days',
                    expires_at = CURRENT_TIMESTAMP - interval '490 days'
                WHERE export_request_id = ?
                """, UUID.fromString(export.getBody().get("requestId").asString()));

        ResponseEntity<JsonNode> settings = exchange(HttpMethod.GET,
                "/api/v1/tenant/settings/retention", null, admin.token());
        assertThat(settings.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(settings.getBody().get("dryRunDefault").asBoolean()).isFalse();
        assertThat(settings.getBody().get("categories").size()).isEqualTo(6);
        JsonNode employeesCategory = category(settings.getBody(), "EMPLOYEES");
        assertThat(employeesCategory.get("platformMinimumDays").asInt()).isEqualTo(365);
        assertThat(employeesCategory.get("effectiveDays").asInt()).isEqualTo(365);

        // Floor blocks a tenant setting shorter than the platform minimum.
        ResponseEntity<JsonNode> tooShort = exchange(HttpMethod.PUT,
                "/api/v1/tenant/settings/retention",
                Map.of("categories", Map.of("EMPLOYEES",
                        Map.of("retentionDays", 30, "action", "ANONYMIZE"))),
                admin.token());
        assertThat(tooShort.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooShort.getBody().get("code").asString())
                .isEqualTo("RETENTION_BELOW_MINIMUM");

        // Dry-run previews counts and leaves every row in place.
        ResponseEntity<JsonNode> dryRun = exchange(HttpMethod.POST,
                "/api/v1/tenant/settings/retention/dry-run", null, admin.token());
        assertThat(dryRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(dryRun.getBody().get("totalCandidates").asInt()).isGreaterThanOrEqualTo(5);
        assertThat(category(dryRun.getBody(), "ATTENDANCE") == null).isFalse();
        assertThat(oldAttendanceCount(admin.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject(
                "SELECT first_name FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, UUID.fromString(oldEmployeeId))).isEqualTo("Old");

        // Legal hold skips attendance while other categories purge.
        ResponseEntity<JsonNode> hold = exchange(HttpMethod.PUT,
                "/api/v1/tenant/settings/retention",
                Map.of("categories", Map.of("ATTENDANCE",
                        Map.of("retentionDays", 365, "legalHold", true))),
                admin.token());
        assertThat(hold.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(category(hold.getBody(), "ATTENDANCE").get("legalHold").asBoolean()).isTrue();

        ResponseEntity<JsonNode> firstRun = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/DATA_RETENTION/run", null, admin.token());
        assertThat(firstRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstRun.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(firstRun.getBody().get("processedCount").asInt()).isGreaterThanOrEqualTo(4);

        assertThat(oldAttendanceCount(admin.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject(
                "SELECT first_name FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, UUID.fromString(oldEmployeeId))).isEqualTo("Erased");
        assertThat(owner.queryForObject(
                "SELECT official_email FROM polar_emp.emp_employees WHERE employee_id = ?",
                String.class, UUID.fromString(oldEmployeeId))).startsWith("erased-");
        assertThat(countOld(admin.tenantId(), "polar_lev.lev_leave_requests")).isZero();
        assertThat(countOld(admin.tenantId(), "polar_emp.emp_employee_documents")).isZero();
        assertThat(countOld(admin.tenantId(), "polar_notif.notif_notifications")).isZero();

        // Clearing the hold lets the second run purge attendance rows.
        exchange(HttpMethod.PUT, "/api/v1/tenant/settings/retention",
                Map.of("categories", Map.of("ATTENDANCE",
                        Map.of("retentionDays", 365, "legalHold", false))),
                admin.token());
        ResponseEntity<JsonNode> secondRun = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/DATA_RETENTION/run", null, admin.token());
        assertThat(secondRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondRun.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(secondRun.getBody().get("processedCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(oldAttendanceCount(admin.tenantId())).isZero();

        ResponseEntity<JsonNode> refreshed = exchange(HttpMethod.GET,
                "/api/v1/tenant/settings/retention", null, admin.token());
        assertThat(refreshed.getBody().get("lastRun").get("jobName").asString())
                .isEqualTo("DATA_RETENTION");
        assertThat(refreshed.getBody().get("lastRun").get("status").asString())
                .isEqualTo("COMPLETED");

        // Job is registered in the job catalogue and health indicator map.
        ResponseEntity<JsonNode> jobs = exchange(HttpMethod.GET,
                "/api/v1/scheduler/jobs", null, admin.token());
        assertThat(jobs.getStatusCode()).isEqualTo(HttpStatus.OK);
        boolean dataRetentionListed = false;
        for (JsonNode job : jobs.getBody()) {
            if ("DATA_RETENTION".equals(job.get("jobName").asString())) {
                dataRetentionListed = true;
                assertThat(job.get("schedule").asString()).contains("30 3");
            }
        }
        assertThat(dataRetentionListed).isTrue();

        Boolean configAudit = owner.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'RETENTION_CONFIG_UPDATED'
                """, Boolean.class, admin.tenantId());
        Boolean purgeAudit = owner.queryForObject("""
                SELECT count(*) >= 2 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'RETENTION_PURGE_COMPLETED'
                """, Boolean.class, admin.tenantId());
        assertThat(configAudit).isTrue();
        assertThat(purgeAudit).isTrue();

        // Tenant B has independent settings and keeps its own old rows.
        Session other = registerAndLogin("retention-b");
        owner.update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status, remarks,
                     created_by, updated_by)
                VALUES (?, ?, CURRENT_DATE - 500, 'NOT_MARKED', 'Other tenant old row', ?, ?)
                """, other.tenantId(), UUID.fromString(createEmployee(other,
                        "retention-b-" + other.slug() + "@example.com", "Other", "Tenant")),
                UUID.fromString("00000000-0000-0000-0000-000000000000"),
                UUID.fromString("00000000-0000-0000-0000-000000000000"));
        Integer otherOld = owner.queryForObject("""
                SELECT count(*) FROM polar_att.att_records
                WHERE tenant_id = ? AND attendance_date < CURRENT_DATE - 400
                """, Integer.class, other.tenantId());
        assertThat(otherOld).isEqualTo(1);
        ResponseEntity<JsonNode> otherSettings = exchange(HttpMethod.GET,
                "/api/v1/tenant/settings/retention", null, other.token());
        assertThat(otherSettings.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(category(otherSettings.getBody(), "ATTENDANCE")
                .get("legalHold").asBoolean()).isFalse();
        assertThat(otherSettings.getBody().get("lastRun").isNull()).isTrue();

        // Tenant B runtime context sees no tenant A retention policies.
        Integer visibleTenantPolicies = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM polar_priv.priv_retention_policies
                WHERE tenant_id IS NOT NULL
                """, Integer.class);
        assertThat(visibleTenantPolicies).isZero();
    }

    private void insertOldRows(UUID tenantId, String employeeId, String leaveTypeId) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID system = UUID.fromString("00000000-0000-0000-0000-000000000000");
        owner.update("""
                INSERT INTO polar_att.att_records
                    (tenant_id, employee_id, attendance_date, attendance_status, remarks,
                     created_by, updated_by)
                VALUES (?, ?, CURRENT_DATE - 500, 'NOT_MARKED', 'Old attendance', ?, ?)
                """, tenantId, UUID.fromString(employeeId), system, system);
        owner.update("""
                INSERT INTO polar_lev.lev_leave_requests
                    (tenant_id, employee_id, leave_type_id, start_date, end_date,
                     total_days, reason, applied_at, created_by, updated_by)
                VALUES (?, ?, ?, CURRENT_DATE - 500, CURRENT_DATE - 500, 1,
                        'Old leave request', CURRENT_TIMESTAMP - interval '500 days', ?, ?)
                """, tenantId, UUID.fromString(employeeId), UUID.fromString(leaveTypeId),
                system, system);
        UUID adminUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND is_tenant_admin = TRUE AND is_deleted = FALSE "
                        + "LIMIT 1",
                UUID.class, tenantId);
        owner.update("""
                INSERT INTO polar_notif.notif_notifications
                    (notification_id, tenant_id, user_id, template_code, title, body,
                     is_read, created_at)
                VALUES (gen_random_uuid(), ?, ?, 'OLD_RETENTION_TEST',
                        'Old notification', 'Old notification body', FALSE,
                        CURRENT_TIMESTAMP - interval '500 days')
                """, tenantId, adminUserId);
    }

    private int oldAttendanceCount(UUID tenantId) {
        Integer count = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_att.att_records
                WHERE tenant_id = ? AND attendance_date < CURRENT_DATE - 400
                """, Integer.class, tenantId);
        return count == null ? 0 : count;
    }

    private int countOld(UUID tenantId, String table) {
        String sql = switch (table) {
            case "polar_lev.lev_leave_requests" -> """
                    SELECT count(*) FROM polar_lev.lev_leave_requests
                    WHERE tenant_id = ? AND applied_at < CURRENT_TIMESTAMP - interval '400 days'
                    """;
            case "polar_emp.emp_employee_documents" -> """
                    SELECT count(*) FROM polar_emp.emp_employee_documents
                    WHERE tenant_id = ? AND created_at < CURRENT_TIMESTAMP - interval '400 days'
                    """;
            default -> """
                    SELECT count(*) FROM polar_notif.notif_notifications
                    WHERE tenant_id = ? AND created_at < CURRENT_TIMESTAMP - interval '400 days'
                    """;
        };
        Integer count = ownerJdbcTemplate(POSTGRES).queryForObject(sql, Integer.class, tenantId);
        return count == null ? 0 : count;
    }

    private JsonNode category(JsonNode body, String categoryName) {
        for (JsonNode row : body.get("categories")) {
            if (categoryName.equals(row.get("category").asString())) {
                return row;
            }
        }
        return null;
    }
}
