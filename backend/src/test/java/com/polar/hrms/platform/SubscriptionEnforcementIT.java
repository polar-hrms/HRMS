package com.polar.hrms.platform;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.platform.service.TenantSubscriptionService.SubscriptionAccess;
import com.polar.hrms.scheduler.service.ReportScheduleJob;
import com.polar.hrms.support.PlatformAuthTestHelper;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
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
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 2: subscription trial enforcement, IST expiry boundary, plan requests,
 * platform activation, reminders, audit and report skip.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class SubscriptionEnforcementIT extends Phase9ITSupport {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Autowired
    private TenantSubscriptionService subscriptionService;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private ReportScheduleJob reportScheduleJob;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void trialUsesPlanTrialDaysIstBoundaryAndServerSideExpiry() {
        Session tenant = registerAndLogin("trial-ist");
        Session employee = createTenantUserWithPermissions(
                tenant, "locked-employee-" + tenant.slug() + "@example.com",
                List.of("ATTENDANCE_READ_SELF"), "Locked", "Employee");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        Map<String, Object> row = owner.queryForMap("""
                SELECT current_period_start, current_period_end, trial_ends_at,
                       subscription_status, trial_reminder_stage, trial_expiry_recorded
                  FROM polar_tenant.tenant_subscriptions
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenant.tenantId());
        assertThat(row.get("subscription_status")).isEqualTo("TRIAL");
        LocalDate periodStart = ((java.sql.Date) row.get("current_period_start")).toLocalDate();
        LocalDate periodEnd = ((java.sql.Date) row.get("current_period_end")).toLocalDate();
        assertThat(periodEnd).isEqualTo(periodStart.plusDays(14));
        Instant trialEndsAt = ((java.sql.Timestamp) row.get("trial_ends_at")).toInstant();
        assertThat(trialEndsAt.atZone(IST).toLocalDate()).isEqualTo(periodEnd);
        assertThat(trialEndsAt.atZone(IST).toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);

        ResponseEntity<JsonNode> status = exchange(
                HttpMethod.GET, "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(status.getBody().get("locked").asBoolean()).isFalse();
        assertThat(status.getBody().get("status").asString()).isEqualTo("TRIAL");
        assertThat(status.getBody().get("trialDaysRemaining").asLong()).isEqualTo(14);

        // Explicit IST midnight boundary: one millisecond before is allowed,
        // exactly at the boundary is expired.
        SubscriptionAccess before = transactionCallback.executeInTenant(
                tenant.tenantId(),
                () -> subscriptionService.evaluateAt(
                        tenant.tenantId(), trialEndsAt.minusMillis(1)));
        SubscriptionAccess at = transactionCallback.executeInTenant(
                tenant.tenantId(),
                () -> subscriptionService.evaluateAt(tenant.tenantId(), trialEndsAt));
        assertThat(before.locked()).isFalse();
        assertThat(at.locked()).isTrue();
        assertThat(at.trialExpired()).isTrue();

        assertThat(exchange(HttpMethod.GET,
                "/api/v1/org/employment-types?size=10", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        // Expire now (server clock, independent of any scheduler).
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET trial_ends_at = CURRENT_TIMESTAMP - INTERVAL '1 second',
                       updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenant.tenantId());

        ResponseEntity<JsonNode> blocked = exchange(HttpMethod.GET,
                "/api/v1/org/employment-types?size=10", null, tenant.token());
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blocked.getBody().get("code").asString())
                .isEqualTo("SUBSCRIPTION_REQUIRED");

        // Allowed while locked.
        assertThat(exchange(HttpMethod.GET, "/api/v1/auth/me", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/notifications", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/announcements", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(HttpMethod.GET, "/api/v1/me/data-export", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> lockedStatus = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(lockedStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lockedStatus.getBody().get("locked").asBoolean()).isTrue();
        assertThat(lockedStatus.getBody().get("trialExpired").asBoolean()).isTrue();

        ResponseEntity<JsonNode> plans = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/plans", null, tenant.token());
        assertThat(plans.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(plans.getBody().toString())
                .doesNotContain("\"code\":\"FREE\"")
                .contains("STARTER");
        for (JsonNode plan : plans.getBody()) {
            assertThat(plan.get("code").asString()).isNotEqualTo("FREE");
        }

        // Locked non-admin tenant user cannot request a plan.
        ResponseEntity<JsonNode> employeeStatus = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, employee.token());
        assertThat(employeeStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(employeeStatus.getBody().get("locked").asBoolean()).isTrue();
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/plans", null, employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/tenant/subscription/requests",
                Map.of("planCode", "STARTER"), employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Expiry audit is recorded once on the first blocked request.
        Long expiryEvents = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_TRIAL_EXPIRED'
                """, Long.class, tenant.tenantId());
        assertThat(expiryEvents).isEqualTo(1);
        exchange(HttpMethod.GET, "/api/v1/org/employment-types?size=10", null, tenant.token());
        Long expiryAfterSecond = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_TRIAL_EXPIRED'
                """, Long.class, tenant.tenantId());
        assertThat(expiryAfterSecond).isEqualTo(1);
    }

    @Test
    void tenantRequestPlatformApprovalActivatesAndRejectLeavesLocked() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Session tenant = registerAndLogin("approve-flow");
        expireTrial(owner, tenant.tenantId());

        ResponseEntity<JsonNode> free = exchange(HttpMethod.POST,
                "/api/v1/tenant/subscription/requests",
                Map.of("planCode", "FREE"), tenant.token());
        assertThat(free.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(free.getBody().get("code").asString()).isEqualTo("PLAN_NOT_SUBSCRIBEABLE");

        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/tenant/subscription/requests",
                Map.of("planCode", "STARTER", "note", "Need more seats"), tenant.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().get("status").asString()).isEqualTo("PENDING");
        assertThat(created.getBody().get("planCode").asString()).isEqualTo("STARTER");
        UUID requestId = UUID.fromString(created.getBody().get("requestId").asString());

        assertThat(exchange(HttpMethod.POST, "/api/v1/tenant/subscription/requests",
                Map.of("planCode", "PROFESSIONAL"), tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/requests", null, tenant.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).hasSize(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_REQUESTED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);

        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);
        ResponseEntity<JsonNode> pending = exchange(HttpMethod.GET,
                "/api/v1/platform/subscription-requests?status=PENDING", null, platformToken);
        assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pending.getBody().toString()).contains(requestId.toString());

        // Approve needs step-up.
        ResponseEntity<JsonNode> noStepUp = exchange(HttpMethod.POST,
                "/api/v1/platform/subscription-requests/" + requestId + "/approve",
                Map.of("note", "Payment received"), platformToken);
        assertThat(noStepUp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(noStepUp.getBody().get("code").asString()).isEqualTo("STEP_UP_REQUIRED");

        String stepUp = PlatformAuthTestHelper.stepUpToken(
                restTemplate, platformToken, "platform.admin@polar.local",
                platformAdminPassword);
        ResponseEntity<JsonNode> approved = platformExchangeWithStepUp(
                HttpMethod.POST,
                "/api/v1/platform/subscription-requests/" + requestId + "/approve",
                Map.of("note", "Offline payment received"), platformToken, stepUp);
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.getBody().get("subscriptionId").asString()).isNotBlank();

        ResponseEntity<JsonNode> status = exchange(HttpMethod.GET,
                "/api/v1/tenant/subscription/status", null, tenant.token());
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(status.getBody().get("locked").asBoolean()).isFalse();
        assertThat(status.getBody().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(status.getBody().get("planCode").asString()).isEqualTo("STARTER");
        assertThat(exchange(HttpMethod.GET, "/api/v1/org/employment-types?size=10",
                null, tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(owner.queryForObject("""
                SELECT subscription_status FROM polar_tenant.tenant_subscriptions
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, String.class, tenant.tenantId())).isEqualTo("ACTIVE");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_REQUEST_APPROVED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_ACTIVATED'
                """, Long.class, tenant.tenantId())).isEqualTo(1);
        assertThat(exchange(HttpMethod.GET, "/api/v1/notifications", null, tenant.token())
                .getBody().toString()).contains("Subscription activated");

        // Reject flow: a second tenant sends a request that the platform rejects.
        Session second = registerAndLogin("reject-flow");
        expireTrial(owner, second.tenantId());
        ResponseEntity<JsonNode> secondRequest = exchange(HttpMethod.POST,
                "/api/v1/tenant/subscription/requests",
                Map.of("planCode", "PROFESSIONAL"), second.token());
        assertThat(secondRequest.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID secondRequestId = UUID.fromString(
                secondRequest.getBody().get("requestId").asString());
        String stepUpAgain = PlatformAuthTestHelper.stepUpToken(
                restTemplate, platformToken, "platform.admin@polar.local",
                platformAdminPassword);
        ResponseEntity<JsonNode> rejected = platformExchangeWithStepUp(
                HttpMethod.POST,
                "/api/v1/platform/subscription-requests/" + secondRequestId + "/reject",
                Map.of("note", "Offline payment not received"), platformToken, stepUpAgain);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("status").asString()).isEqualTo("REJECTED");
        assertThat(exchange(HttpMethod.GET, "/api/v1/tenant/subscription/status",
                null, second.token()).getBody().get("locked").asBoolean()).isTrue();
        assertThat(exchange(HttpMethod.GET, "/api/v1/org/employment-types?size=10",
                null, second.token()).getBody().get("code").asString())
                .isEqualTo("SUBSCRIPTION_REQUIRED");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_REQUEST_REJECTED'
                """, Long.class, second.tenantId())).isEqualTo(1);
    }

    @Test
    void remindersAreSentOnceAtSevenThreeAndOneDaysAndReportsSkipLockedTenants() {
        Session tenant = registerAndLogin("reminder-flow");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        LocalDate today = LocalDate.now(IST);

        triggerJob(tenant, "SUBSCRIPTION_TRIAL_REMINDER");
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ? AND template_code LIKE 'SUBSCRIPTION_TRIAL_REMINDER_%'
                """, Long.class, tenant.tenantId())).isZero();

        setTrialEnd(owner, tenant.tenantId(), today.plusDays(7));
        ResponseEntity<JsonNode> atSeven = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/SUBSCRIPTION_TRIAL_REMINDER/run",
                null, tenant.token());
        assertThat(atSeven.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(atSeven.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(atSeven.getBody().get("processedCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(reminderCount(owner, tenant.tenantId(), 7)).isEqualTo(1);

        // Same threshold does not send twice.
        triggerJob(tenant, "SUBSCRIPTION_TRIAL_REMINDER");
        assertThat(reminderCount(owner, tenant.tenantId(), 7)).isEqualTo(1);

        setTrialEnd(owner, tenant.tenantId(), today.plusDays(3));
        triggerJob(tenant, "SUBSCRIPTION_TRIAL_REMINDER");
        assertThat(reminderCount(owner, tenant.tenantId(), 3)).isEqualTo(1);

        setTrialEnd(owner, tenant.tenantId(), today.plusDays(1));
        triggerJob(tenant, "SUBSCRIPTION_TRIAL_REMINDER");
        assertThat(reminderCount(owner, tenant.tenantId(), 1)).isEqualTo(1);
        assertThat(owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                 WHERE tenant_id = ? AND action = 'SUBSCRIPTION_TRIAL_REMINDER_SENT'
                """, Long.class, tenant.tenantId())).isEqualTo(3);

        // Locked tenant: scheduled reports are skipped.
        expireTrial(owner, tenant.tenantId());
        int processed = transactionCallback.executeInTenant(
                tenant.tenantId(), () -> reportScheduleJob.execute(tenant.tenantId()));
        assertThat(processed).isZero();
    }

    @Test
    void everyTenantApiRouteIsGatedInLockedTrialActiveAndSuspendedStates() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        List<Route> routes = tenantRoutes();
        assertThat(routes).isNotEmpty();

        // Locked: non-allowlisted routes return 403 SUBSCRIPTION_REQUIRED.
        Session locked = registerAndLogin("sweep-locked");
        expireTrial(owner, locked.tenantId());
        for (Route route : routes) {
            ResponseEntity<String> response = callRoute(route, locked.token());
            String body = response.getBody() == null ? "" : response.getBody();
            if (isAllowed(route.path())) {
                assertThat(body)
                        .as("allowlisted route was locked: %s", route)
                        .doesNotContain("SUBSCRIPTION_REQUIRED");
            } else {
                assertThat(response.getStatusCode())
                        .as("locked %s %s", route.method(), route.path())
                        .isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(body)
                        .as("locked %s %s", route.method(), route.path())
                        .contains("SUBSCRIPTION_REQUIRED");
            }
        }

        // Trial: no route is blocked by subscription enforcement.
        Session trial = registerAndLogin("sweep-trial");
        for (Route route : routes) {
            assertNotSubscriptionBlocked(route, trial.token());
        }

        // Active: no route is blocked by subscription enforcement.
        Session active = registerAndLogin("sweep-active");
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET subscription_status = 'ACTIVE', trial_ends_at = NULL,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, active.tenantId());
        for (Route route : routes) {
            assertNotSubscriptionBlocked(route, active.token());
        }

        // Suspended: the existing tenant-session guard rejects every route.
        Session suspended = registerAndLogin("sweep-suspended");
        owner.update("""
                UPDATE polar_tenant.tenant_tenants
                   SET status = 0, is_active = FALSE, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ?
                """, suspended.tenantId());
        for (Route route : routes) {
            ResponseEntity<String> response = callRoute(route, suspended.token());
            assertThat(response.getStatusCode())
                    .as("suspended %s %s", route.method(), route.path())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(response.getBody() == null ? "" : response.getBody())
                    .as("suspended %s %s", route.method(), route.path())
                    .contains("TOKEN_REVOKED");
        }
    }

    private void assertNotSubscriptionBlocked(Route route, String token) {
        ResponseEntity<String> response = callRoute(route, token);
        assertThat(response.getBody() == null ? "" : response.getBody())
                .as("%s %s", route.method(), route.path())
                .doesNotContain("SUBSCRIPTION_REQUIRED");
    }

    private List<Route> tenantRoutes() {
        Set<String> seen = new LinkedHashSet<>();
        List<Route> routes = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry
                : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            Set<org.springframework.web.bind.annotation.RequestMethod> methods =
                    info.getMethodsCondition().getMethods();
            List<org.springframework.web.bind.annotation.RequestMethod> methodList =
                    methods.isEmpty()
                            ? List.of(org.springframework.web.bind.annotation.RequestMethod.GET)
                            : new ArrayList<>(methods);
            for (String pattern : info.getPatternValues()) {
                if (!pattern.startsWith("/api/v1/")
                        || pattern.startsWith("/api/v1/platform")) {
                    continue;
                }
                // Auth endpoints are always allowlisted and logout/reset
                // calls would invalidate the sweep session.
                if (pattern.startsWith("/api/v1/auth")) {
                    continue;
                }
                String path = pattern.replaceAll("\\{[^/]+\\}", UUID.randomUUID().toString());
                for (var method : methodList) {
                    String key = method + " " + path;
                    if (seen.add(key)) {
                        routes.add(new Route(method.name(), path));
                    }
                }
            }
        }
        return routes;
    }

    private ResponseEntity<String> callRoute(Route route, String token) {
        HttpHeaders headers = jsonHeaders(token);
        HttpEntity<Object> entity;
        if ("GET".equals(route.method()) || "DELETE".equals(route.method())) {
            entity = new HttpEntity<>(headers);
        } else {
            entity = new HttpEntity<>(Map.of(), headers);
        }
        return restTemplate.exchange(route.path(), HttpMethod.valueOf(route.method()),
                entity, String.class);
    }

    private boolean isAllowed(String path) {
        List<String> allowed = List.of(
                "/api/v1/auth", "/api/v1/notifications", "/api/v1/privacy",
                "/api/v1/me/data-export", "/api/v1/tenant/subscription",
                "/api/v1/tenant/announcements", "/api/v1/tenant/billing");
        for (String prefix : allowed) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return path.matches("^/api/v1/employees/[^/]+/data-export(/.*)?$");
    }

    private ResponseEntity<JsonNode> platformExchangeWithStepUp(
            HttpMethod method, String path, Object body, String token, String stepUp) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        headers.set("X-Step-Up-Token", stepUp);
        return restTemplate.exchange(path, method,
                new HttpEntity<>(body, headers), JsonNode.class);
    }

    private void expireTrial(JdbcTemplate owner, UUID tenantId) {
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET trial_ends_at = CURRENT_TIMESTAMP - INTERVAL '1 second',
                       updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, tenantId);
    }

    private void setTrialEnd(JdbcTemplate owner, UUID tenantId, LocalDate expiryDate) {
        Instant endsAt = expiryDate.atStartOfDay(IST).toInstant();
        owner.update("""
                UPDATE polar_tenant.tenant_subscriptions
                   SET trial_ends_at = ?, updated_at = CURRENT_TIMESTAMP
                 WHERE tenant_id = ? AND is_deleted = FALSE
                """, java.sql.Timestamp.from(endsAt), tenantId);
    }

    private long reminderCount(JdbcTemplate owner, UUID tenantId, int threshold) {
        Long count = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                 WHERE tenant_id = ? AND template_code = ?
                """, Long.class, tenantId, "SUBSCRIPTION_TRIAL_REMINDER_" + threshold);
        return count == null ? 0 : count;
    }

    private record Route(String method, String path) {
    }
}
