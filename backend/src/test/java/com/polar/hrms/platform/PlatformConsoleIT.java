package com.polar.hrms.platform;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.support.PlatformAuthTestHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
 * PADM-007/009/010/012/019/021/023: platform settings, tenant 360, support
 * tools, audit filters and health details.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformConsoleIT extends Phase9ITSupport {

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
    void settingsAreAllowListedValidatedAuditedAndHealthIsPlatformOnly() {
        String token = PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
        String stepUp = PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword);
        HttpHeaders headers = jsonHeaders(token);
        headers.set("X-Step-Up-Token", stepUp);

        ResponseEntity<JsonNode> read = exchange(HttpMethod.GET, "/api/v1/platform/settings", null, token);
        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(read.getBody().get("values").get("registration.open").asBoolean()).isTrue();
        assertThat(read.getBody().get("values").has("jwt.secret")).isFalse();
        assertThat(read.getBody().get("secretStatus").has("jwt")).isTrue();
        assertThat(read.getBody().get("legalNotice").asString()).contains("pending legal review");

        ResponseEntity<JsonNode> bad = restTemplate.exchange(
                "/api/v1/platform/settings", HttpMethod.PUT,
                new HttpEntity<>(Map.of("values", Map.of("subscription.trial_days", 999)), headers),
                JsonNode.class);
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> added = restTemplate.exchange(
                "/api/v1/platform/settings", HttpMethod.PUT,
                new HttpEntity<>(Map.of("values", Map.of("subscription.trial_days", 21, "registration.open", true)), headers),
                JsonNode.class);
        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?action=PLATFORM_SETTINGS_UPDATED&q=trial_days&size=10",
                null, token);
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audit.getBody().get("totalElements").asLong()).isGreaterThanOrEqualTo(1);

        ResponseEntity<JsonNode> health = exchange(HttpMethod.GET, "/api/v1/platform/health", null, token);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody().get("status").asString()).isEqualTo("UP");
        assertThat(health.getBody().get("components").has("database")).isTrue();
        assertThat(health.getBody().get("components").has("backup")).isTrue();

        ResponseEntity<JsonNode> anonymous = restTemplate.exchange(
                "/api/v1/platform/health", HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), JsonNode.class);
        assertThat(anonymous.getStatusCode()).isIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
    }

    @Test
    void ipAllowlistIsOptionalAndDoesNotLockOutWhenEmpty() {
        String token = PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
        String stepUp = PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword);
        HttpHeaders headers = jsonHeaders(token);
        headers.set("X-Step-Up-Token", stepUp);

        ResponseEntity<JsonNode> enabled = restTemplate.exchange(
                "/api/v1/platform/settings", HttpMethod.PUT,
                new HttpEntity<>(Map.of("values", Map.of(
                        "security.ip_allowlist_enabled", true,
                        "security.ip_allowlist", "10.0.0.0/8")), headers),
                JsonNode.class);
        assertThat(enabled.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> blocked = exchange(HttpMethod.GET,
                "/api/v1/platform/settings", null, token);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blocked.getBody().get("code").asString()).isEqualTo("IP_NOT_ALLOWED");

        // Lockout protection: enabled with an empty list allows access.
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_sys.sys_app_settings
                   SET setting_value = '""'::jsonb
                 WHERE setting_key = 'security.ip_allowlist'
                """);
        ResponseEntity<JsonNode> noLockout = exchange(HttpMethod.GET,
                "/api/v1/platform/settings", null, token);
        assertThat(noLockout.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> disabled = restTemplate.exchange(
                "/api/v1/platform/settings", HttpMethod.PUT,
                new HttpEntity<>(Map.of("values", Map.of(
                        "security.ip_allowlist_enabled", false,
                        "security.ip_allowlist", "127.0.0.1")), headers),
                JsonNode.class);
        assertThat(disabled.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void tenantRegistrySearchFiltersAndPaginatesPast100Tenants() {
        String token = PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
        org.springframework.jdbc.core.JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID system = java.util.UUID.fromString("00000000-0000-0000-0000-000000000000");
        owner.update("""
                INSERT INTO polar_tenant.tenant_tenants
                    (tenant_id, slug, legal_name, display_name, business_email,
                     contact_person, contact_number, status, is_active, is_deleted,
                     created_by, updated_by)
                SELECT gen_random_uuid(), 'scale-' || lpad(i::text, 3, '0'),
                       'Scale Legal ' || i, 'Scale Tenant ' || i,
                       'scale-' || lpad(i::text, 3, '0') || '@example.com',
                       'Scale Owner', '9999999999', 1, TRUE, FALSE, ?, ?
                  FROM generate_series(0, 104) AS i
                """, system, system);
        owner.update("""
                INSERT INTO polar_tenant.tenant_subscriptions
                    (subscription_id, tenant_id, plan_id, subscription_status,
                     current_period_start, current_period_end, status, is_active,
                     is_deleted, created_by, updated_by)
                SELECT gen_random_uuid(), t.tenant_id, p.plan_id, 'ACTIVE',
                       CURRENT_DATE, CURRENT_DATE + 30, 1, TRUE, FALSE, ?, ?
                  FROM polar_tenant.tenant_tenants t
                  JOIN (SELECT plan_id, code FROM polar_sys.sys_subscription_plans
                         WHERE is_deleted = FALSE AND code = 'FREE' LIMIT 1) p ON TRUE
                 WHERE t.slug LIKE 'scale-%'
                """, system, system);

        ResponseEntity<JsonNode> firstPage = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=scale-&page=0&size=10", null, token);
        assertThat(firstPage.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstPage.getBody().get("totalElements").asLong()).isEqualTo(105);
        assertThat(firstPage.getBody().get("content").size()).isEqualTo(10);

        ResponseEntity<JsonNode> lastPage = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=scale-&page=10&size=10", null, token);
        assertThat(lastPage.getBody().get("content").size()).isEqualTo(5);
        assertThat(lastPage.getBody().get("totalElements").asLong()).isEqualTo(105);

        ResponseEntity<JsonNode> emailSearch = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=scale-074@example.com", null, token);
        assertThat(emailSearch.getBody().get("totalElements").asLong()).isEqualTo(1);
        assertThat(emailSearch.getBody().get("content").get(0).get("slug").asString())
                .isEqualTo("scale-074");

        ResponseEntity<JsonNode> suspended = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=scale-&status=2", null, token);
        assertThat(suspended.getBody().get("totalElements").asLong()).isZero();

        ResponseEntity<JsonNode> byPlan = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=scale-&planCode=FREE", null, token);
        assertThat(byPlan.getBody().get("totalElements").asLong()).isEqualTo(105);

        String deepLinkId = emailSearch.getBody().get("content").get(0).get("tenantId").asString();
        ResponseEntity<JsonNode> deepLink = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants/" + deepLinkId, null, token);
        assertThat(deepLink.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void tenants360SupportAndDeliveryLogWork() {
        String token = PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
        String slug = "console" + UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<JsonNode> registered = restTemplate.postForEntity("/api/v1/auth/register",
                Map.of("organizationName", "Console Test Org", "slug", slug,
                        "businessEmail", slug + "@example.com", "contactPerson", "Test Owner",
                        "contactNumber", "9999999999", "adminFullName", "Test Admin",
                        "adminEmail", "admin-" + slug + "@example.com",
                        "adminPassword", "StrongPass#2026"), JsonNode.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> tenants = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants?q=" + slug + "&status=1&size=10", null, token);
        assertThat(tenants.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode content = tenants.getBody().get("content");
        assertThat(content.size()).isGreaterThanOrEqualTo(1);
        UUID tenantId = UUID.fromString(content.get(0).get("tenantId").asString());

        ResponseEntity<JsonNode> detail = exchange(HttpMethod.GET,
                "/api/v1/platform/tenants/" + tenantId, null, token);
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detail.getBody().has("tenant")).isTrue();
        assertThat(detail.getBody().has("subscription")).isTrue();
        assertThat(detail.getBody().has("usage")).isTrue();

        ResponseEntity<JsonNode> announcement = platformExchange(HttpMethod.POST,
                "/api/v1/platform/announcements",
                Map.of("title", "Maintenance", "body", "Planned maintenance window.",
                        "targetStatus", 1, "sendNow", true), token);
        assertThat(announcement.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(announcement.getBody().get("status").asString()).isEqualTo("SENT");
        assertThat(announcement.getBody().get("deliveries").size()).isGreaterThanOrEqualTo(1);
        assertThat(announcement.getBody().get("personalDataWarning").asString()).contains("personal data");

        ResponseEntity<JsonNode> contact = platformExchange(HttpMethod.POST,
                "/api/v1/platform/contact-log",
                Map.of("tenantId", tenantId.toString(), "contactType", "CALL",
                        "subject", "Check-in", "notes", "Discussed renewal options"), token);
        assertThat(contact.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> support = platformExchange(HttpMethod.POST,
                "/api/v1/platform/support-requests",
                Map.of("tenantId", tenantId.toString(), "subject", "Login question",
                        "description", "Tenant admin cannot find SSO setting.", "priority", "MEDIUM"), token);
        assertThat(support.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(support.getBody().get("personalDataWarning").asString()).contains("personal data");

        ResponseEntity<JsonNode> audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?q=Maintenance&size=10", null, token);
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audit.getBody().get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
    }
}
