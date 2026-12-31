package com.polar.hrms.platform;

import com.polar.hrms.support.PlatformAuthTestHelper;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.scheduler.service.TenantJobRunner;
import com.polar.hrms.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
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

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PADM-001 / D11: offboarding keeps tenant access during the grace period so
 * the tenant can self-export; platform export and archive are metadata-only
 * manifests; the grace expiry job suspends the tenant when the period ends;
 * permanent purge stays disabled by default.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TenantOffboardingIT extends Phase9ITSupport {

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

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private TenantJobRunner tenantJobRunner;

    @Autowired
    private tools.jackson.databind.json.JsonMapper objectMapper;

    @Test
    void offboardingKeepsAccessDuringGraceAndStopsAtGraceEnd() {
        String platformToken = platformAdminToken();
        Session closing = registerAndLogin("offboard-close");
        Session other = registerAndLogin("offboard-other");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        ResponseEntity<JsonNode> scheduled = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/offboard",
                Map.of("reason", "Contract ended", "graceDays", 30),
                platformToken);
        assertThat(scheduled.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(scheduled.getBody().get("status").asString()).isEqualTo("SCHEDULED");
        String offboardingId = scheduled.getBody().get("offboardingId").asString();
        assertThat(offboardingId).isNotBlank();

        // D11: the tenant stays ACTIVE and keeps access during the grace period.
        Integer tenantStatus = owner.queryForObject(
                "SELECT status FROM polar_tenant.tenant_tenants WHERE tenant_id = ?",
                Integer.class, closing.tenantId());
        assertThat(tenantStatus).isEqualTo(1);
        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", closing.email(), "password", PASSWORD),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);

        Integer scheduledAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'TENANT_OFFBOARD_SCHEDULED'
                """, Integer.class, closing.tenantId());
        assertThat(scheduledAudit).isEqualTo(1);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events", null,
                platformToken).getBody().toString())
                .contains("TENANT_OFFBOARD_SCHEDULED");

        // Tenant administrator can export its own data during the grace period.
        ResponseEntity<JsonNode> ownExport = restTemplate.exchange(
                "/api/v1/tenant/export",
                HttpMethod.POST,
                new HttpEntity<>(jsonHeaders(closing.token())),
                JsonNode.class);
        assertThat(ownExport.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownExport.getBody().get("sections").get("employees").toString())
                .contains(closing.email())
                .doesNotContain(other.email());
        assertThat(actions(auditEvents(closing, "action=TENANT_EXPORT_REQUESTED&size=10")))
                .contains("TENANT_EXPORT_REQUESTED");
        Integer selfExportFiles = owner.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'TENANT_SELF_EXPORT' AND is_deleted = FALSE
                """, Integer.class, closing.tenantId());
        assertThat(selfExportFiles).isEqualTo(1);

        // PADM-001: the platform export is a metadata-only manifest.
        ResponseEntity<JsonNode> manifest = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/export",
                null,
                platformToken);
        assertThat(manifest.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode manifestBody = manifest.getBody();
        assertThat(manifestBody.get("schemaVersion").asString())
                .isEqualTo("platform-manifest/v1");
        assertThat(manifestBody.get("purpose").asString()).isEqualTo("METADATA_ONLY");
        assertThat(manifestBody.get("sections")).isNull();
        assertThat(manifestBody.get("counts").get("employees").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(manifestBody.get("checksums").get("employees").asString())
                .startsWith("sha256:");
        assertThat(manifestBody.get("tenantExport").isNull()).isFalse();
        assertThat(manifestBody.get("tenantExport").get("fileId").isNull()).isFalse();
        String manifestText = manifestBody.toString();
        String employeeFirstName = owner.queryForObject(
                "SELECT first_name FROM polar_emp.emp_employees WHERE tenant_id = ? LIMIT 1",
                String.class, closing.tenantId());
        assertThat(manifestText)
                .doesNotContain(closing.email())
                .doesNotContain("personalEmail")
                .doesNotContain("officialEmail")
                .doesNotContain("contactNumber")
                .doesNotContain("dateOfJoining")
                .doesNotContain("firstName")
                .doesNotContain("attendanceId")
                .doesNotContain("leaveRequestId")
                .doesNotContain("contentBase64");
        if (employeeFirstName != null && employeeFirstName.length() > 2) {
            assertThat(manifestText).doesNotContain(employeeFirstName);
        }
        Integer exportAudit = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'TENANT_EXPORT_REQUESTED'
                """, Integer.class, closing.tenantId());
        assertThat(exportAudit).isEqualTo(2);

        // Platform admin cannot reach tenant employee content through any endpoint.
        ResponseEntity<JsonNode> platformEmployees = exchange(
                HttpMethod.GET, "/api/v1/employees", null, platformToken);
        assertThat(platformEmployees.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/export",
                null,
                other.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Archive is refused during the grace period.
        ResponseEntity<JsonNode> earlyArchive = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/offboarding/archive",
                null,
                platformToken);
        assertThat(earlyArchive.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(earlyArchive.getBody().get("code").asString())
                .isEqualTo("OFFBOARDING_GRACE_ACTIVE");

        // Grace ends: the scheduled job suspends the tenant and ends access.
        owner.update("""
                UPDATE polar_tenant.tenant_offboarding_requests
                SET scheduled_archive_at = CURRENT_TIMESTAMP - INTERVAL '1 day'
                WHERE tenant_id = ? AND offboarding_id = ?::uuid
                """, closing.tenantId(), offboardingId);
        TenantJobRunner.JobRunResult jobResult = tenantJobRunner.runForTenant(
                closing.tenantId(), JobRun.OFFBOARDING_GRACE_EXPIRY);
        assertThat(jobResult.status()).isEqualTo(JobRun.STATUS_COMPLETED);

        Integer statusAfterGrace = owner.queryForObject(
                "SELECT status FROM polar_tenant.tenant_tenants WHERE tenant_id = ?",
                Integer.class, closing.tenantId());
        assertThat(statusAfterGrace).isEqualTo(2);
        ResponseEntity<JsonNode> loginAfterGrace = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", closing.email(), "password", PASSWORD),
                        jsonHeaders(null)),
                JsonNode.class);
        assertThat(loginAfterGrace.getStatusCode().is2xxSuccessful()).isFalse();
        ResponseEntity<JsonNode> existingTokenAfterGrace = exchange(
                HttpMethod.GET, "/api/v1/org/profile", null, closing.token());
        assertThat(existingTokenAfterGrace.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Archive after grace stores a metadata-only manifest, not HR content.
        ResponseEntity<JsonNode> archived = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/offboarding/archive",
                null,
                platformToken);
        assertThat(archived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archived.getBody().get("status").asString()).isEqualTo("ARCHIVED");
        assertThat(archived.getBody().get("archiveFileId").isNull()).isFalse();

        Map<String, Object> archiveRow = owner.queryForMap("""
                SELECT owner_type, original_filename, size_bytes, sha256, storage_key
                FROM polar_sys.sys_files WHERE file_id = ?::uuid
                """, archived.getBody().get("archiveFileId").asString());
        assertThat(archiveRow.get("owner_type")).isEqualTo("TENANT_OFFBOARD_MANIFEST");
        byte[] archivedBytes = fileStorageService.read(archiveRow.get("storage_key").toString());
        String archivedText = new String(archivedBytes, StandardCharsets.UTF_8);
        JsonNode archivedManifest = objectMapper.readTree(archivedText);
        assertThat(archivedManifest.get("counts").get("employees").asLong())
                .isGreaterThanOrEqualTo(1);
        assertThat(archivedManifest.get("tenantExport").get("fileId").isNull()).isFalse();
        assertThat(archivedText)
                .doesNotContain(closing.email())
                .doesNotContain("personalEmail")
                .doesNotContain("contentBase64");

        // Purge stays disabled by default and older archives stay untouched.
        ResponseEntity<JsonNode> purge = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + closing.tenantId() + "/offboarding/purge",
                null,
                platformToken);
        assertThat(purge.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(purge.getBody().get("code").asString()).isEqualTo("PURGE_DISABLED");
        Boolean deleted = owner.queryForObject(
                "SELECT is_deleted FROM polar_tenant.tenant_tenants WHERE tenant_id = ?",
                Boolean.class, closing.tenantId());
        assertThat(deleted).isFalse();

        // The other tenant is unaffected and can still export its own data.
        Integer otherStatus = owner.queryForObject(
                "SELECT status FROM polar_tenant.tenant_tenants WHERE tenant_id = ?",
                Integer.class, other.tenantId());
        assertThat(otherStatus).isEqualTo(1);
        ResponseEntity<JsonNode> otherExport = restTemplate.exchange(
                "/api/v1/tenant/export",
                HttpMethod.POST,
                new HttpEntity<>(jsonHeaders(other.token())),
                JsonNode.class);
        assertThat(otherExport.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherExport.getBody().get("sections").get("employees").toString())
                .doesNotContain(closing.email());
    }

    @Test
    void platformManifestExcludesFileNamesAndContent() {
        String platformToken = platformAdminToken();
        Session session = registerAndLogin("offboard-files");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        byte[] content = "employee personal document bytes".getBytes(StandardCharsets.UTF_8);
        String storageKey = fileStorageService.store(session.tenantId(), content);
        UUID fileId = UUID.randomUUID();
        try {
            owner.update("""
                    INSERT INTO polar_sys.sys_files
                        (file_id, tenant_id, owner_type, owner_id, original_filename,
                         content_type, size_bytes, sha256, storage_key,
                         created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, 'EMPLOYEE_DOCUMENT', ?, 'aadhaar-secret-name.txt', 'text/plain', ?, ?, ?,
                            ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                    """, fileId, session.tenantId(), UUID.randomUUID(), (long) content.length,
                    FileStorageService.sha256(content), storageKey,
                    session.tenantId(), session.tenantId());

            ResponseEntity<JsonNode> manifest = exchange(
                    HttpMethod.GET,
                    "/api/v1/platform/tenants/" + session.tenantId() + "/export",
                    null,
                    platformToken);
            assertThat(manifest.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(manifest.getBody().get("counts").get("documentFiles").asLong())
                    .isEqualTo(1);
            JsonNode files = manifest.getBody().get("files");
            assertThat(files.size()).isEqualTo(1);
            assertThat(files.get(0).get("fileId").asString()).isEqualTo(fileId.toString());
            assertThat(files.get(0).get("sizeBytes").asLong()).isEqualTo((long) content.length);
            assertThat(files.get(0).get("sha256").asString())
                    .isEqualTo(FileStorageService.sha256(content));
            String text = manifest.getBody().toString();
            assertThat(text)
                    .doesNotContain("aadhaar-secret-name.txt")
                    .doesNotContain(Base64.getEncoder().encodeToString(content))
                    .doesNotContain(session.email());
        } finally {
            fileStorageService.deleteQuietly(storageKey);
        }
    }

    @Test
    void tenantSelfExportStillIncludesDocumentFileContentsAndCompletionFlags() {
        Session session = registerAndLogin("offboard-own-files");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        byte[] content = "employee document bytes".getBytes(StandardCharsets.UTF_8);
        String storageKey = fileStorageService.store(session.tenantId(), content);
        UUID fileId = UUID.randomUUID();
        try {
            owner.update("""
                    INSERT INTO polar_sys.sys_files
                        (file_id, tenant_id, owner_type, owner_id, original_filename,
                         content_type, size_bytes, sha256, storage_key,
                         created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, 'EMPLOYEE_DOCUMENT', ?, 'id-proof.txt', 'text/plain', ?, ?, ?,
                            ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                    """, fileId, session.tenantId(), UUID.randomUUID(), (long) content.length,
                    FileStorageService.sha256(content), storageKey,
                    session.tenantId(), session.tenantId());

            ResponseEntity<JsonNode> complete = restTemplate.exchange(
                    "/api/v1/tenant/export",
                    HttpMethod.POST,
                    new HttpEntity<>(jsonHeaders(session.token())),
                    JsonNode.class);
            assertThat(complete.getStatusCode()).isEqualTo(HttpStatus.OK);
            JsonNode metadata = complete.getBody().get("metadata");
            assertThat(metadata.get("complete").asBoolean()).isTrue();
            assertThat(metadata.get("truncated").asBoolean()).isFalse();
            assertThat(metadata.get("truncatedSections").size()).isZero();
            JsonNode files = complete.getBody().get("sections").get("documentFiles");
            assertThat(files.size()).isEqualTo(1);
            assertThat(files.get(0).get("fileId").asString()).isEqualTo(fileId.toString());
            assertThat(files.get(0).get("contentMissing").asBoolean()).isFalse();
            assertThat(files.get(0).get("contentBase64").asString())
                    .isEqualTo(Base64.getEncoder().encodeToString(content));

            // A missing stored file marks the export incomplete instead of
            // silently returning only metadata.
            UUID missingFileId = UUID.randomUUID();
            owner.update("""
                    INSERT INTO polar_sys.sys_files
                        (file_id, tenant_id, owner_type, owner_id, original_filename,
                         content_type, size_bytes, sha256, storage_key,
                         created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, 'EMPLOYEE_DOCUMENT', ?, 'missing.txt', 'text/plain', 1, ?, ?,
                            ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                    """, missingFileId, session.tenantId(), UUID.randomUUID(),
                    FileStorageService.sha256(new byte[]{1}),
                    session.tenantId() + "/missing-file",
                    session.tenantId(), session.tenantId());

            ResponseEntity<JsonNode> truncated = restTemplate.exchange(
                    "/api/v1/tenant/export",
                    HttpMethod.POST,
                    new HttpEntity<>(jsonHeaders(session.token())),
                    JsonNode.class);
            assertThat(truncated.getStatusCode()).isEqualTo(HttpStatus.OK);
            JsonNode truncatedMetadata = truncated.getBody().get("metadata");
            assertThat(truncatedMetadata.get("complete").asBoolean()).isFalse();
            assertThat(truncatedMetadata.get("truncated").asBoolean()).isTrue();
            assertThat(truncatedMetadata.get("missingFileContent").asBoolean()).isTrue();
            assertThat(truncatedMetadata.get("truncatedSections").toString())
                    .contains("documentFiles");
            JsonNode truncatedFiles = truncated.getBody().get("sections").get("documentFiles");
            JsonNode missingRow = null;
            for (JsonNode row : truncatedFiles) {
                if (missingFileId.toString().equals(row.get("fileId").asString())) {
                    missingRow = row;
                }
            }
            assertThat(missingRow).isNotNull();
            assertThat(missingRow.get("contentMissing").asBoolean()).isTrue();
            assertThat(missingRow.get("contentBase64").isNull()).isTrue();
        } finally {
            fileStorageService.deleteQuietly(storageKey);
        }
    }

    protected String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }
}
