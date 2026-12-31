package com.polar.hrms.platform;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.support.PlatformAuthTestHelper;
import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 11 verification: global masters are readable by tenant administrators,
 * writable only by PLATFORM_ADMIN, and new tenants are provisioned with a
 * TRIAL subscription on the default plan.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestPropertySource(properties = "app.master.seed.enabled=true")
class PlatformGlobalFoundationIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Test
    void tenantAdminCannotCreateGlobalMasterData() {
        Session session = registerAndLogin("gmaster");

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/platform/countries",
                Map.of("isoCode", "ZZ", "iso3Code", "ZZZ", "name", "Forbidden Land"),
                session.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer created = owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_countries WHERE iso_code = 'ZZ'",
                Integer.class);
        assertThat(created).isZero();
    }

    @Test
    void tenantAdminReadsGlobalReferenceData() {
        Session session = registerAndLogin("gread");

        ResponseEntity<JsonNode> countries = exchange(
                HttpMethod.GET, "/api/v1/platform/countries?size=300", null, session.token());
        assertThat(countries.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(countries.getBody().get("totalElements").asInt()).isGreaterThanOrEqualTo(249);
        JsonNode india = null;
        for (JsonNode country : countries.getBody().get("content")) {
            if ("IN".equals(country.get("isoCode").asString())) {
                india = country;
                break;
            }
        }
        assertThat(india).isNotNull();
        assertThat(india.get("isDefault").asBoolean()).isTrue();

        ResponseEntity<JsonNode> states = exchange(
                HttpMethod.GET, "/api/v1/platform/states?countryCode=IN", null, session.token());
        assertThat(states.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(states.getBody()).hasSize(36);

        ResponseEntity<JsonNode> currencies = exchange(
                HttpMethod.GET, "/api/v1/platform/currencies", null, session.token());
        assertThat(currencies.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(currencies.getBody()).isNotEmpty();

        ResponseEntity<JsonNode> timezones = exchange(
                HttpMethod.GET, "/api/v1/platform/timezones", null, session.token());
        assertThat(timezones.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(timezones.getBody().toString()).contains("Asia/Kolkata");

        ResponseEntity<JsonNode> employmentTypes = exchange(
                HttpMethod.GET, "/api/v1/platform/employment-types", null, session.token());
        assertThat(employmentTypes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(employmentTypes.getBody()).isNotEmpty();
    }

    @Test
    void newTenantReceivesPlatformEmploymentTypesWithoutManualSetup() {
        // TC-GF-01: provisioning copies the Pattern A baseline in the same
        // transaction as the tenant, so the first authenticated read succeeds.
        Session session = registerAndLogin("gseed");

        ResponseEntity<JsonNode> types = exchange(
                HttpMethod.GET, "/api/v1/org/employment-types?size=100", null, session.token());
        assertThat(types.getStatusCode()).isEqualTo(HttpStatus.OK);
        boolean permanent = false;
        for (JsonNode type : types.getBody().get("content")) {
            if ("Permanent".equals(type.get("employmentTypeName").asString())) {
                permanent = true;
            }
        }
        assertThat(permanent).isTrue();

        ResponseEntity<JsonNode> leaveTypes = exchange(
                HttpMethod.GET, "/api/v1/leave/types", null, session.token());
        assertThat(leaveTypes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(leaveTypes.getBody()).isNotEmpty();

        // The import endpoint is idempotent: a second run inserts nothing.
        ResponseEntity<JsonNode> imported = exchange(
                HttpMethod.POST, "/api/v1/org/employment-types/import-platform-defaults",
                null, session.token());
        assertThat(imported.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(imported.getBody().get("inserted").asInt()).isZero();
    }

    @Test
    void newTenantGetsTrialSubscriptionOnFreePlan() {
        Session session = registerAndLogin("gtrial");

        ResponseEntity<JsonNode> subscription = exchange(
                HttpMethod.GET, "/api/v1/tenant/subscription", null, session.token());
        assertThat(subscription.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(subscription.getBody().get("status").asString()).isEqualTo("TRIAL");
        assertThat(subscription.getBody().get("planCode").asString()).isEqualTo("FREE");
        assertThat(subscription.getBody().get("usage")).isNotEmpty();

        ResponseEntity<JsonNode> usage = exchange(
                HttpMethod.GET, "/api/v1/tenant/usage", null, session.token());
        assertThat(usage.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(usage.getBody().toString()).contains("MAX_EMPLOYEES");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer subscriptions = owner.queryForObject(
                "SELECT count(*) FROM polar_tenant.tenant_subscriptions WHERE tenant_id = ?",
                Integer.class,
                session.tenantId());
        assertThat(subscriptions).isEqualTo(1);

        Integer usageRows = owner.queryForObject(
                "SELECT count(*) FROM polar_tenant.tenant_feature_usage WHERE tenant_id = ?",
                Integer.class,
                session.tenantId());
        assertThat(usageRows).isGreaterThan(0);
    }

    @Test
    void platformAdministratorHasNoTenantSubscription() {
        // A platform administrator carries no tenant context, so tenant-scoped
        // subscription reads are rejected even though the role is privileged.
        ResponseEntity<JsonNode> subscription = exchange(
                HttpMethod.GET, "/api/v1/tenant/subscription", null, platformAdminToken());
        assertThat(subscription.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void platformAdminManagesGlobalMastersAndPlans() {
        String token = platformAdminToken();

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/platform/countries",
                Map.of("isoCode", "XK", "iso3Code", "XKX", "name", "Kosovo"),
                token);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().get("isoCode").asString()).isEqualTo("XK");

        ResponseEntity<JsonNode> plans = exchange(
                HttpMethod.GET, "/api/v1/platform/subscription-plans", null, token);
        assertThat(plans.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(plans.getBody().toString()).contains("FREE");

        ResponseEntity<JsonNode> features = exchange(
                HttpMethod.GET, "/api/v1/platform/features", null, token);
        assertThat(features.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(features.getBody().toString()).contains("MAX_EMPLOYEES");

        ResponseEntity<JsonNode> workflows = exchange(
                HttpMethod.GET, "/api/v1/platform/workflow-templates", null, token);
        assertThat(workflows.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(workflows.getBody()).isNotEmpty();

        ResponseEntity<JsonNode> notificationTemplates = exchange(
                HttpMethod.GET, "/api/v1/platform/notification-templates", null, token);
        assertThat(notificationTemplates.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(notificationTemplates.getBody()).isNotEmpty();

        ResponseEntity<JsonNode> billing = exchange(
                HttpMethod.GET, "/api/v1/platform/dashboard/billing", null, token);
        assertThat(billing.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(billing.getBody().has("mrr")).isTrue();
    }

    @Test
    void cityEditIsVisibleToTenantsImmediately() {
        String platformToken = platformAdminToken();
        Session tenant = registerAndLogin("gcity");

        ResponseEntity<JsonNode> states = exchange(
                HttpMethod.GET, "/api/v1/platform/states?countryCode=IN", null, platformToken);
        assertThat(states.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode state = states.getBody().get(0);
        String stateId = state.get("stateId").asString();

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/platform/cities",
                Map.of("stateId", stateId, "name", "Phase Eleven City", "pinCode", "560099"),
                platformToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String cityId = created.getBody().get("cityId").asString();

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/platform/cities/" + cityId,
                Map.of("stateId", stateId, "name", "Phase Eleven City Renamed", "pinCode", "560100"),
                platformToken);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("name").asString()).isEqualTo("Phase Eleven City Renamed");
        assertThat(updated.getBody().get("pinCode").asString()).isEqualTo("560100");

        // A tenant reads the same row straight away: no cache sits between the
        // platform write and the tenant-facing reference endpoint.
        ResponseEntity<JsonNode> tenantCities = exchange(
                HttpMethod.GET, "/api/v1/platform/cities?stateId=" + stateId, null, tenant.token());
        assertThat(tenantCities.getStatusCode()).isEqualTo(HttpStatus.OK);
        boolean visible = false;
        for (JsonNode city : tenantCities.getBody()) {
            if (cityId.equals(city.get("cityId").asString())) {
                visible = "Phase Eleven City Renamed".equals(city.get("name").asString());
            }
        }
        assertThat(visible).isTrue();
    }

    @Test
    void billingSummaryAggregatesEveryTenantAcrossRls() {
        // Two separate tenants plus their TRIAL subscriptions are read in one
        // cross-tenant query, which only works through the platform policy that
        // V40.1 adds on the RLS-forced subscription tables.
        registerAndLogin("gbill-a");
        registerAndLogin("gbill-b");

        ResponseEntity<JsonNode> billing = exchange(
                HttpMethod.GET, "/api/v1/platform/dashboard/billing", null, platformAdminToken());
        assertThat(billing.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(billing.getBody().get("tenantCount").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(billing.getBody().get("trialCount").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(billing.getBody().get("distribution").toString()).contains("FREE");
    }

    @Test
    void platformAdminReadsTenantStatusHistoryAndTenantAdminIsForbidden() {
        Session session = registerAndLogin("history");
        String platformToken = platformAdminToken();

        ResponseEntity<JsonNode> tenantDenied = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + session.tenantId() + "/status-history",
                null,
                session.token());
        assertThat(tenantDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> suspended = platformExchange(
                HttpMethod.PATCH,
                "/api/v1/platform/tenants/" + session.tenantId() + "/status",
                Map.of("status", "SUSPENDED", "reason", "Non-payment"),
                platformToken);
        assertThat(suspended.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + session.tenantId() + "/status-history",
                null,
                platformToken);
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody().isArray()).isTrue();
        assertThat(history.getBody().size()).isGreaterThanOrEqualTo(1);
        JsonNode latest = history.getBody().get(history.getBody().size() - 1);
        assertThat(latest.get("toStatus").asInt()).isEqualTo(2);
        assertThat(latest.get("changedReason").asString()).isEqualTo("Non-payment");
        assertThat(latest.get("statusChangeId").asString()).isNotBlank();

        ResponseEntity<JsonNode> missing = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + UUID.randomUUID() + "/status-history",
                null,
                platformToken);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }

    private ResponseEntity<JsonNode> platformExchange(
            HttpMethod method, String path, Object body, String token) {
        HttpHeaders headers = jsonHeaders(token);
        if (PlatformRoles.stepUpRequired(method.name(), path)) {
            headers.set("X-Step-Up-Token",
                    PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword));
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private Session registerAndLogin(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest registration = new TenantRegistrationRequest(
                "Org " + slug,
                slug,
                "hello-" + slug + "@example.com",
                "HR Contact",
                "+91 90000 00000",
                "HR Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> registered = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(registration, jsonHeaders(null)),
                TenantRegistrationResponse.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_tenant.tenant_users SET email_verified = TRUE "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                registered.getBody().tenantId(), email);

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);

        return new Session(
                login.getBody().accessToken(),
                registered.getBody().tenantId(),
                email,
                slug);
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, Object body, String accessToken) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, jsonHeaders(accessToken)),
                JsonNode.class);
    }

    private HttpHeaders jsonHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    private record Session(String token, UUID tenantId, String email, String slug) {
    }
}
