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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M2-02: platform-admin tenant plan change with downgrade guard, history,
 * audit and tenant notification.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class SubscriptionPlanChangeIT extends Phase9ITSupport {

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
    void platformAdminChangesTenantPlanWithHistoryAuditAndDowngradeGuard() {
        String platformToken = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String upgradeCode = "UPG_" + suffix;
        createPlan(platformToken, upgradeCode,
                Map.of("MAX_EMPLOYEES", 50L, "MAX_BRANCHES", 5L));

        Session tenant = registerAndLogin("plan-change");
        Session otherTenant = registerAndLogin("plan-change-other");

        // Tenant admins cannot call the platform plan-change endpoint.
        ResponseEntity<JsonNode> forbidden = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", upgradeCode, "reason", "self service"),
                tenant.token());
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> changed = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", upgradeCode, "reason", "Growth plan agreed"),
                platformToken);
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changed.getBody().get("planCode").asString()).isEqualTo(upgradeCode);
        assertThat(changed.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(changed.getBody().get("usage").toString()).contains("MAX_EMPLOYEES");

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/history",
                null,
                platformToken);
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody().size()).isEqualTo(1);
        assertThat(history.getBody().get(0).get("fromPlanCode").asString()).isEqualTo("FREE");
        assertThat(history.getBody().get(0).get("toPlanCode").asString()).isEqualTo(upgradeCode);
        assertThat(history.getBody().get(0).get("status")).isNull();
        assertThat(history.getBody().get(0).get("toStatus").asString()).isEqualTo("ACTIVE");

        assertThat(actions(auditEvents(tenant,
                "action=SUBSCRIPTION_PLAN_CHANGED&size=10")))
                .contains("SUBSCRIPTION_PLAN_CHANGED");
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events", null,
                platformToken).getBody().toString())
                .contains("SUBSCRIPTION_PLAN_CHANGED");

        // Target plan whose employee limit is below live usage blocks the change.
        String lowerCode = "LOW_" + suffix;
        createPlan(platformToken, lowerCode, Map.of("MAX_EMPLOYEES", 0L));
        ResponseEntity<JsonNode> blocked = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", lowerCode, "reason", "Downgrade"),
                platformToken);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blocked.getBody().get("code").asString()).isEqualTo("PLAN_DOWNGRADE_BLOCKED");

        // A plan change for one tenant leaves another tenant on its own plan.
        ResponseEntity<JsonNode> otherSubscription = exchange(
                HttpMethod.GET, "/api/v1/tenant/subscription", null, otherTenant.token());
        assertThat(otherSubscription.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherSubscription.getBody().get("planCode").asString()).isEqualTo("FREE");
    }

    @Test
    void retiredFeaturesAreNoLongerAdvertisedOrSynced() {
        Session tenant = registerAndLogin("plan-features");
        ResponseEntity<JsonNode> subscription = exchange(
                HttpMethod.GET, "/api/v1/tenant/subscription", null, tenant.token());
        assertThat(subscription.getStatusCode()).isEqualTo(HttpStatus.OK);
        String usage = subscription.getBody().get("usage").toString();
        assertThat(usage).contains("MAX_EMPLOYEES");
        assertThat(usage)
                .doesNotContain("API_ACCESS")
                .doesNotContain("API_CALLS_PER_MONTH")
                .doesNotContain("ADVANCED_REPORTS");

        String platformToken = platformAdminToken();
        ResponseEntity<JsonNode> plans = exchange(
                HttpMethod.GET, "/api/v1/platform/subscription-plans", null, platformToken);
        assertThat(plans.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(plans.getBody().toString())
                .doesNotContain("API_ACCESS")
                .doesNotContain("API_CALLS_PER_MONTH")
                .doesNotContain("ADVANCED_REPORTS");

        ResponseEntity<JsonNode> features = exchange(
                HttpMethod.GET, "/api/v1/platform/features", null, platformToken);
        assertThat(features.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(features.getBody().toString())
                .doesNotContain("API_ACCESS")
                .doesNotContain("API_CALLS_PER_MONTH")
                .doesNotContain("ADVANCED_REPORTS");
    }

    @Test
    void unsoldFeatureLimitsAreRejected() {
        String platformToken = platformAdminToken();
        String code = "UNS_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/platform/subscription-plans",
                Map.of(
                        "code", code,
                        "name", "Plan " + code,
                        "monthlyPrice", 100,
                        "annualPrice", 1000,
                        "currencyCode", "INR",
                        "trialDays", 14,
                        "publicPlan", true,
                        "sortOrder", 901,
                        "active", true,
                        "featureLimits", Map.of("API_ACCESS", 1L)),
                platformToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(created.getBody().get("code").asString()).isEqualTo("FEATURE_NOT_SOLD");
    }

    @Test
    void planFeatureLimitsAreEnforcedAfterPlanChange() {
        String platformToken = platformAdminToken();
        String code = "BRZ_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        createPlan(platformToken, code, Map.of("MAX_BRANCHES", 0L, "MAX_EMPLOYEES", 50L));
        Session tenant = registerAndLogin("plan-entitlement");
        ResponseEntity<JsonNode> changed = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", code, "reason", "Enforcement check"),
                platformToken);
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changed.getBody().toString())
                .contains("MAX_BRANCHES")
                .doesNotContain("API_ACCESS");

        ResponseEntity<JsonNode> branch = exchange(
                HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", "BR0" + UUID.randomUUID().toString().substring(0, 4),
                        "branchName", "Blocked Branch"),
                tenant.token());
        assertThat(branch.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(branch.getBody().get("code").asString()).isEqualTo("PLAN_LIMIT_REACHED");
    }

    @Test
    void subscriptionAssignmentIsCreateOnlyAndRecordsHistoryAndAudit() {
        String platformToken = platformAdminToken();
        Session tenant = registerAndLogin("assign-only");

        ResponseEntity<JsonNode> duplicate = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription",
                Map.of("planCode", "FREE", "reason", "Second assignment"),
                platformToken);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("SUBSCRIPTION_ALREADY_EXISTS");

        ResponseEntity<JsonNode> unknownPlan = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription",
                Map.of("planCode", "NO_SUCH_PLAN"),
                platformToken);
        assertThat(unknownPlan.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> cancelledStatus = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription",
                Map.of("planCode", "FREE", "status", "CANCELLED"),
                platformToken);
        assertThat(cancelledStatus.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Simulate a tenant without a live subscription (cancelled by billing).
        cancelLiveSubscription(tenant.tenantId());

        String code = "ASN_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        createPlan(platformToken, code, Map.of("MAX_EMPLOYEES", 40L, "MAX_BRANCHES", 3L));
        ResponseEntity<JsonNode> assigned = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription",
                Map.of("planCode", code, "periodDays", 30, "reason", "New contract"),
                platformToken);
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assigned.getBody().get("planCode").asString()).isEqualTo(code);

        ResponseEntity<JsonNode> assignedHistory = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/history",
                null,
                platformToken);
        assertThat(assignedHistory.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assignedHistory.getBody().size()).isEqualTo(1);
        assertThat(assignedHistory.getBody().toString())
                .contains("New contract")
                .contains(code);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events?size=100", null,
                platformToken).getBody().toString())
                .contains("PLATFORM_SUBSCRIPTION_ASSIGNED");

        ResponseEntity<JsonNode> secondAssignment = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription",
                Map.of("planCode", "FREE"),
                platformToken);
        assertThat(secondAssignment.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(secondAssignment.getBody().get("code").asString())
                .isEqualTo("SUBSCRIPTION_ALREADY_EXISTS");
    }

    @Test
    void planChangeBlocksBranchLimitDowngradeAndSerializesConcurrentChanges() throws Exception {
        String platformToken = platformAdminToken();
        Session tenant = registerAndLogin("plan-branch");
        ResponseEntity<JsonNode> branch = exchange(
                HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", "BR" + UUID.randomUUID().toString().substring(0, 4),
                        "branchName", "Main Branch"),
                tenant.token());
        assertThat(branch.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String zeroBranch = "ZBR_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        createPlan(platformToken, zeroBranch, Map.of("MAX_BRANCHES", 0L, "MAX_EMPLOYEES", 50L));
        ResponseEntity<JsonNode> blockedBranch = platformExchange(
                HttpMethod.POST,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                Map.of("planCode", zeroBranch, "reason", "Branch downgrade"),
                platformToken);
        assertThat(blockedBranch.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(blockedBranch.getBody().get("code").asString())
                .isEqualTo("PLAN_DOWNGRADE_BLOCKED");

        String first = "CNA_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String second = "CNB_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        createPlan(platformToken, first, Map.of("MAX_EMPLOYEES", 60L, "MAX_BRANCHES", 5L));
        createPlan(platformToken, second, Map.of("MAX_EMPLOYEES", 70L, "MAX_BRANCHES", 6L));

        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<HttpStatus> callFirst = () -> {
                start.await();
                return HttpStatus.valueOf(platformExchange(
                        HttpMethod.POST,
                        "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                        Map.of("planCode", first, "reason", "Concurrent A"),
                        platformToken).getStatusCode().value());
            };
            java.util.concurrent.Callable<HttpStatus> callSecond = () -> {
                start.await();
                return HttpStatus.valueOf(platformExchange(
                        HttpMethod.POST,
                        "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/change",
                        Map.of("planCode", second, "reason", "Concurrent B"),
                        platformToken).getStatusCode().value());
            };
            var futureA = pool.submit(callFirst);
            var futureB = pool.submit(callSecond);
            start.countDown();
            HttpStatus statusA = futureA.get(60, java.util.concurrent.TimeUnit.SECONDS);
            HttpStatus statusB = futureB.get(60, java.util.concurrent.TimeUnit.SECONDS);
            // Serialized: both may succeed in either order, or the loser conflicts.
            assertThat(java.util.List.of(statusA, statusB))
                    .contains(HttpStatus.OK);
            assertThat(java.util.List.of(statusA, statusB))
                    .allMatch(status -> status == HttpStatus.OK || status == HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
        }

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/subscription/history",
                null,
                platformToken);
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        int targetChanges = 0;
        for (JsonNode entry : history.getBody()) {
            String toPlan = entry.path("toPlanCode").asString();
            if (first.equals(toPlan) || second.equals(toPlan)) {
                targetChanges++;
            }
        }
        assertThat(targetChanges).isBetween(1, 2);
    }

    private void cancelLiveSubscription(UUID tenantId) {
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT set_config('app.tenant_id', '" + tenantId + "', true)");
            }
            try (var update = connection.prepareStatement(
                    "UPDATE polar_tenant.tenant_subscriptions SET subscription_status = 'CANCELLED' "
                            + "WHERE tenant_id = ? AND is_deleted = FALSE")) {
                update.setObject(1, tenantId);
                assertThat(update.executeUpdate()).isGreaterThanOrEqualTo(1);
            }
            connection.commit();
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Unable to cancel subscription in test", exception);
        }
    }

    private void createPlan(String platformToken, String code, Map<String, Long> limits) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/platform/subscription-plans",
                Map.of(
                        "code", code,
                        "name", "Plan " + code,
                        "monthlyPrice", 100,
                        "annualPrice", 1000,
                        "currencyCode", "INR",
                        "trialDays", 14,
                        "publicPlan", true,
                        "sortOrder", 900,
                        "active", true,
                        "featureLimits", limits),
                platformToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    protected String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }

}
