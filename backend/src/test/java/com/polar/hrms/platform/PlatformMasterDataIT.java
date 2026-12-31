package com.polar.hrms.platform;

import com.polar.hrms.support.PlatformAuthTestHelper;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PADM-020: master data writes are audited with before/after, deactivation is
 * guarded by tenant references, imports validate before any write, and
 * broadcast supports a dry run.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformMasterDataIT extends Phase9ITSupport {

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

    @Test
    void masterCreateUpdateAndDeactivateAreAuditedWithBeforeAfter() {
        String token = platformAdminToken();
        String code = "AUD_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/platform/genders",
                Map.of("code", code, "name", "Audited Gender"),
                token);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = created.getBody().get("id").asString();

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT, "/api/v1/platform/genders/" + id,
                Map.of("code", code, "name", "Renamed Gender", "active", true),
                token);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        String createdAudit = exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events?size=200",
                null, token).getBody().toString();
        assertThat(createdAudit).contains("PLATFORM_MASTER_CREATED");
        assertThat(createdAudit).contains(code);
        String updatedAudit = exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events?size=200",
                null, token).getBody().toString();
        assertThat(updatedAudit).contains("PLATFORM_MASTER_UPDATED");
        assertThat(updatedAudit).contains("changedFields").contains("name");

        ResponseEntity<JsonNode> deactivated = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/GENDERS/deactivate",
                Map.of("id", id), token);
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deactivated.getBody().get("active").asBoolean()).isFalse();

        String deactivateAudit = exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events?size=200",
                null, token).getBody().toString();
        assertThat(deactivateAudit).contains("PLATFORM_MASTER_DEACTIVATED");
        assertThat(deactivateAudit).contains(id);
    }

    @Test
    void deactivationIsBlockedWhenTenantRecordsReferenceTheMaster() {
        String token = platformAdminToken();
        String code = "REF_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/platform/employment-types",
                Map.of("code", code, "name", "Referenced Type"), token);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = created.getBody().get("id").asString();

        // Create a tenant employment type linked to the new master row so the
        // deactivation guard sees a live reference.
        Session tenant = registerAndLogin("master-ref");
        insertTenantEmploymentType(tenant.tenantId(), id, code);

        ResponseEntity<JsonNode> blocked = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/deactivate",
                Map.of("id", id), token);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blocked.getBody().get("code").asString()).isEqualTo("MASTER_IN_USE");
    }

    @Test
    void importValidatesAllRowsBeforeWritingAndReportsDryRun() {
        String token = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String validCode = "IMP_A_" + suffix;
        String secondCode = "IMP_B_" + suffix;

        ResponseEntity<JsonNode> invalid = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/import",
                Map.of("rows", List.of(
                        Map.of("code", validCode, "name", "Valid Row"),
                        Map.of("code", "bad code!", "name", "Bad Row"))),
                token);
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(invalid.getBody().get("committed").asBoolean()).isFalse();
        assertThat(invalid.getBody().get("inserted").asInt()).isZero();
        assertThat(invalid.getBody().get("errors").size()).isGreaterThanOrEqualTo(1);
        assertThat(rowsWithCode(validCode)).isZero();

        ResponseEntity<JsonNode> duplicateInFile = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/import",
                Map.of("rows", List.of(
                        Map.of("code", validCode, "name", "First"),
                        Map.of("code", validCode, "name", "Second"))),
                token);
        assertThat(duplicateInFile.getBody().get("committed").asBoolean()).isFalse();
        assertThat(duplicateInFile.getBody().get("errors").toString()).contains("Duplicate code");
        assertThat(rowsWithCode(validCode)).isZero();

        ResponseEntity<JsonNode> dryRun = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/import",
                Map.of("dryRun", true, "rows", List.of(
                        Map.of("code", validCode, "name", "Valid Row"),
                        Map.of("code", secondCode, "name", "Second Row"))),
                token);
        assertThat(dryRun.getBody().get("dryRun").asBoolean()).isTrue();
        assertThat(dryRun.getBody().get("validRows").asInt()).isEqualTo(2);
        assertThat(dryRun.getBody().get("inserted").asInt()).isZero();
        assertThat(rowsWithCode(validCode)).isZero();

        ResponseEntity<JsonNode> committed = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/import",
                Map.of("rows", List.of(
                        Map.of("code", validCode, "name", "Valid Row"),
                        Map.of("code", secondCode, "name", "Second Row"))),
                token);
        assertThat(committed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(committed.getBody().get("committed").asBoolean()).isTrue();
        assertThat(committed.getBody().get("inserted").asInt()).isEqualTo(2);
        assertThat(rowsWithCode(validCode)).isEqualTo(1);
        assertThat(rowsWithCode(secondCode)).isEqualTo(1);
        String importAudit = exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events?size=200",
                null, token).getBody().toString();
        assertThat(importAudit).contains("PLATFORM_MASTER_IMPORTED");
    }

    @Test
    void broadcastSupportsDryRunWithoutWritingTenantRows() {
        String token = platformAdminToken();
        registerAndLogin("broadcast-dry");

        ResponseEntity<JsonNode> dryRun = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/broadcast?dryRun=true",
                null, token);
        assertThat(dryRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(dryRun.getBody().get("dryRun").asBoolean()).isTrue();
        assertThat(dryRun.getBody().get("rowsInserted").asInt()).isZero();
        assertThat(dryRun.getBody().get("tenantsScanned").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(dryRun.getBody().get("platformMasterRows").asInt()).isGreaterThanOrEqualTo(1);

        ResponseEntity<JsonNode> real = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/LEAVE_TYPES/broadcast?dryRun=false",
                null, token);
        assertThat(real.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(real.getBody().get("dryRun").asBoolean()).isFalse();
        assertThat(real.getBody().get("tenantsScanned").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void broadcastCapabilitiesCoverEveryGlobalMasterKindAndRejectUnsupportedWithReason() {
        String token = platformAdminToken();
        ResponseEntity<JsonNode> capabilities = exchange(
                HttpMethod.GET, "/api/v1/platform/masters/broadcast-capabilities",
                null, token);
        assertThat(capabilities.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode rows = capabilities.getBody();
        assertThat(rows.isArray()).isTrue();
        assertThat(rows.size()).isEqualTo(10);
        for (String supported : List.of("EMPLOYMENT_TYPES", "LEAVE_TYPES")) {
            JsonNode row = findMaster(rows, supported);
            assertThat(row.get("supported").asBoolean()).isTrue();
            assertThat(row.get("label").asString()).isNotBlank();
        }
        for (String unsupported : List.of(
                "COUNTRIES", "STATES", "CITIES", "GENDERS", "MARITAL_STATUSES",
                "DOCUMENT_CATEGORIES", "PUNCH_TYPES", "ATTENDANCE_STATUSES")) {
            JsonNode row = findMaster(rows, unsupported);
            assertThat(row.get("supported").asBoolean()).isFalse();
            assertThat(row.get("reason").asString()).isNotBlank();
        }

        ResponseEntity<JsonNode> rejected = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/COUNTRIES/broadcast?dryRun=true",
                null, token);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(rejected.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(rejected.getBody().get("message").asString())
                .contains("COUNTRIES").contains("live");

        ResponseEntity<JsonNode> alias = platformExchange(
                HttpMethod.POST, "/api/v1/platform/masters/LEAVE_CATEGORIES/broadcast?dryRun=true",
                null, token);
        assertThat(alias.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(alias.getBody().get("master").asString()).isEqualTo("LEAVE_TYPES");
        assertThat(alias.getBody().get("dryRun").asBoolean()).isTrue();
    }

    private JsonNode findMaster(JsonNode rows, String master) {
        for (JsonNode row : rows) {
            if (master.equals(row.get("master").asString())) {
                return row;
            }
        }
        throw new AssertionError("Missing broadcast capability for " + master);
    }

    private void insertTenantEmploymentType(UUID tenantId, String sysTypeId, String code) {
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT set_config('app.tenant_id', '" + tenantId + "', true)");
            }
            try (var insert = connection.prepareStatement(
                    "INSERT INTO polar_org.org_employment_types "
                            + "(tenant_id, employment_type_code, employment_type_name, "
                            + "sys_employment_type_id, created_by, updated_by) "
                            + "VALUES (?, ?, ?, ?::uuid, ?, ?)")) {
                insert.setObject(1, tenantId);
                insert.setString(2, code);
                insert.setString(3, "Referenced Type");
                insert.setString(4, sysTypeId);
                UUID actor = UUID.randomUUID();
                insert.setObject(5, actor);
                insert.setObject(6, actor);
                assertThat(insert.executeUpdate()).isEqualTo(1);
            }
            connection.commit();
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Unable to insert tenant employment type in test", exception);
        }
    }

    private int rowsWithCode(String code) {
        Integer count = ownerJdbcTemplate(POSTGRES).queryForObject(
                "SELECT count(*) FROM polar_sys.sys_employment_types "
                        + "WHERE upper(code) = ? AND is_deleted = FALSE",
                Integer.class, code);
        return count == null ? 0 : count;
    }

    protected String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }
}
