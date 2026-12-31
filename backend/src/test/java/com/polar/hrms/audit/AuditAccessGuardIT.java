package com.polar.hrms.audit;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuditAccessGuardIT extends Phase9ITSupport {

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
    void employeeWithoutPermissionCannotReadTenantAudit() {
        Session admin = registerAndLogin("audit-guard-employee");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin,
                "audit-guard-employee-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Eve", "Employee");

        assertThat(exchange(HttpMethod.GET, "/api/v1/audit/events", null, employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void auditExportRequiresPermissionAndReturnsCsv() {
        Session admin = registerAndLogin("audit-export");
        createEmployee(admin, "audit-export-" + admin.slug() + "@example.com",
                "Ex", "Porter");
        Session employee = createTenantUserWithRole(POSTGRES, admin,
                "audit-export-emp-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Eve", "Employee");

        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setBearerAuth(admin.token());
        ResponseEntity<String> csv = restTemplate.exchange(
                "/api/v1/audit/events/export?action=EMPLOYEE_CREATED",
                HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers),
                String.class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).contains("text/csv");
        assertThat(csv.getBody()).contains("auditId,occurredAt");
        assertThat(csv.getBody()).contains("EMPLOYEE_CREATED");

        org.springframework.http.HttpHeaders empHeaders = new org.springframework.http.HttpHeaders();
        empHeaders.setBearerAuth(employee.token());
        ResponseEntity<String> forbidden = restTemplate.exchange(
                "/api/v1/audit/events/export", HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(empHeaders), String.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void platformAdminExportsPlatformAuditCsvAndTenantAdminIsDenied() {
        Session platform = platformSession();
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setBearerAuth(platform.token());
        ResponseEntity<String> csv = restTemplate.exchange(
                "/api/v1/platform/audit/events/export", HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers), String.class);
        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).contains("text/csv");
        assertThat(csv.getBody()).contains("auditId,occurredAt");
        assertThat(csv.getBody()).doesNotContain("EMPLOYEE_CREATED");
        assertThat(platformAuditEvents(platform).get("content").valueStream().anyMatch(event ->
                "AUDIT_EXPORTED".equals(event.get("action").asString()))).isTrue();

        Session admin = registerAndLogin("audit-platform-export-denied");
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events/export",
                null, admin.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void unauthenticatedRequestIsRejected() {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/audit/events", null, null);
        assertThat(response.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test
    void tenantAdministratorCannotReadPlatformAudit() {
        Session admin = registerAndLogin("audit-guard-platform");

        assertThat(exchange(
                HttpMethod.GET, "/api/v1/platform/audit/events", null, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void platformAdministratorReadsOnlyPlatformAudit() {
        Session platform = platformSession();

        JsonNode page = platformAuditEvents(platform);
        for (JsonNode event : page.get("content")) {
            assertThat(event.get("tenantId").isNull()).isTrue();
        }

        ResponseEntity<JsonNode> tenantView = exchange(
                HttpMethod.GET, "/api/v1/audit/events", null, platform.token());
        assertThat(tenantView.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test
    void tenantAdminCannotSeePlatformEvents() {
        Session admin = registerAndLogin("audit-platform-boundary");
        createEmployee(admin, "boundary-" + admin.slug() + "@example.com", "Bea", "Boundary");
        Session hr = createTenantUserWithRole(
                POSTGRES, admin,
                "boundary-hr-" + admin.slug() + "@example.com",
                "HR_ADMIN", "Hana", "Hr");

        UUID platformEventId = UUID.randomUUID();
        ownerJdbcTemplate(POSTGRES).update("""
                INSERT INTO polar_audit.audit_events
                    (audit_id, tenant_id, actor_type, action, entity_type, entity_id)
                VALUES (?, NULL, 'SYSTEM', 'TENANT_CREATED', 'TENANT', ?)
                """, platformEventId, platformEventId);

        JsonNode tenantPage = auditEvents(admin, "size=100");
        assertThat(tenantPage.get("totalElements").asLong()).isGreaterThan(0);
        for (JsonNode event : tenantPage.get("content")) {
            assertThat(event.get("tenantId").isNull()).isFalse();
            assertThat(event.get("auditId").asString())
                    .isNotEqualTo(platformEventId.toString());
        }

        JsonNode hrPage = auditEvents(hr, "size=100");
        for (JsonNode event : hrPage.get("content")) {
            assertThat(event.get("tenantId").isNull()).isFalse();
            assertThat(event.get("auditId").asString())
                    .isNotEqualTo(platformEventId.toString());
        }

        // The platform audience sees the platform row and no tenant rows.
        Session platform = platformSession();
        JsonNode platformPage = platformAuditEvents(platform);
        boolean seen = false;
        for (JsonNode event : platformPage.get("content")) {
            assertThat(event.get("tenantId").isNull()).isTrue();
            if (platformEventId.toString().equals(event.get("auditId").asString())) {
                seen = true;
            }
        }
        assertThat(seen).isTrue();

        // The tenant endpoint is not for platform administrators.
        assertThat(exchange(
                HttpMethod.GET, "/api/v1/audit/events", null, platform.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tenantAdministratorSeesOnlyOwnTenantEvents() {
        Session first = registerAndLogin("audit-guard-a");
        Session second = registerAndLogin("audit-guard-b");
        createEmployee(first, "audit-a-" + first.slug() + "@example.com", "Ann", "First");
        createEmployee(second, "audit-b-" + second.slug() + "@example.com", "Bob", "Second");

        JsonNode firstPage = auditEvents(first, "size=100");
        assertThat(firstPage.get("totalElements").asLong()).isGreaterThan(0);
        for (JsonNode event : firstPage.get("content")) {
            assertThat(event.get("tenantId").asString())
                    .isEqualTo(first.tenantId().toString());
        }

        JsonNode secondPage = auditEvents(second, "size=100");
        for (JsonNode event : secondPage.get("content")) {
            assertThat(event.get("tenantId").asString())
                    .isEqualTo(second.tenantId().toString());
        }
    }
}
