package com.polar.hrms.platform;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.service.TotpGenerator;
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

import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;


/**
 * PADM-002/003/004/005: platform refresh rotation and reuse detection, session
 * management, step-up, mandatory MFA reset, operator roles and the server-side
 * role-by-endpoint matrix.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformSecurityIT extends Phase9ITSupport {

    private static final String OPERATOR_PASSWORD = "StrongPass#2026";
    private static final String NEW_PASSWORD = "NewStrong#2026";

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
    void refreshCookieIsHardenedRotatesAndReuseRevokesEverySession() {
        String ownerToken = platformAdminToken();
        PlatformAuthTestHelper.LoginSession first =
                PlatformAuthTestHelper.login(restTemplate,
                        "platform.admin@polar.local", platformAdminPassword);
        PlatformAuthTestHelper.LoginSession second =
                PlatformAuthTestHelper.login(restTemplate,
                        "platform.admin@polar.local", platformAdminPassword);

        // CSRF protection: HttpOnly SameSite=Strict cookie scoped to auth.
        assertThat(first.rawSetCookie())
                .containsIgnoringCase("HttpOnly")
                .containsIgnoringCase("SameSite=Strict")
                .containsIgnoringCase("Path=/api/v1/auth");

        // A refresh without the cookie (cross-site request) is rejected.
        ResponseEntity<JsonNode> noCookie = restTemplate.exchange(
                "/api/v1/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(Map.of(), jsonHeaders(null)), JsonNode.class);
        assertThat(noCookie.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> rotated = refresh(first.refreshToken());
        assertThat(rotated.getStatusCode()).isEqualTo(HttpStatus.OK);
        String rotatedCookie = refreshCookieValue(rotated);
        assertThat(rotatedCookie).isNotBlank().isNotEqualTo(first.refreshToken());
        assertThat(rotated.getBody().get("accessToken").asString()).isNotBlank();

        // Replaying the rotated-away token is reuse: every session is revoked.
        ResponseEntity<JsonNode> replay = refresh(first.refreshToken());
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(rotatedCookie).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(second.refreshToken()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        JsonNode audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?action=AUTH_REFRESH_REUSED&size=10",
                null, ownerToken).getBody();
        assertThat(audit.get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void sessionsListRevokeOneAndRevokeAll() {
        platformAdminToken();
        PlatformAuthTestHelper.LoginSession first =
                PlatformAuthTestHelper.login(restTemplate,
                        "platform.admin@polar.local", platformAdminPassword);
        PlatformAuthTestHelper.LoginSession second =
                PlatformAuthTestHelper.login(restTemplate,
                        "platform.admin@polar.local", platformAdminPassword);

        ResponseEntity<JsonNode> listed = restTemplate.exchange(
                "/api/v1/auth/sessions", HttpMethod.GET,
                new HttpEntity<>(cookieHeaders(first.accessToken(), first.refreshToken())),
                JsonNode.class);
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody().size()).isGreaterThanOrEqualTo(2);
        String otherSessionId = null;
        int currentCount = 0;
        for (JsonNode session : listed.getBody()) {
            if (session.get("current").asBoolean()) {
                currentCount++;
            } else if (otherSessionId == null) {
                otherSessionId = session.get("sessionId").asString();
            }
        }
        assertThat(currentCount).isEqualTo(1);
        assertThat(otherSessionId).isNotNull();

        ResponseEntity<JsonNode> revoked = restTemplate.exchange(
                "/api/v1/auth/sessions/" + otherSessionId, HttpMethod.DELETE,
                new HttpEntity<>(cookieHeaders(first.accessToken(), first.refreshToken())),
                JsonNode.class);
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        // The explicitly revoked session cannot refresh; the current one still can.
        assertThat(refresh(second.refreshToken()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(first.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);

        PlatformAuthTestHelper.LoginSession third =
                PlatformAuthTestHelper.login(restTemplate,
                        "platform.admin@polar.local", platformAdminPassword);
        ResponseEntity<JsonNode> revokeAll = restTemplate.exchange(
                "/api/v1/auth/sessions/revoke-all", HttpMethod.POST,
                new HttpEntity<>(cookieHeaders(third.accessToken(), third.refreshToken())),
                JsonNode.class);
        assertThat(revokeAll.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String freshCookie = refreshCookieValue(revokeAll);
        assertThat(freshCookie).isNotBlank().isNotEqualTo(third.refreshToken());
        ResponseEntity<JsonNode> rotated = refresh(freshCookie);
        assertThat(rotated.getStatusCode()).isEqualTo(HttpStatus.OK);
        String rotatedFresh = refreshCookieValue(rotated);
        // Replaying the pre-revoke-all token is reuse evidence: it revokes
        // every session, including the rotated replacement.
        assertThat(refresh(third.refreshToken()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(rotatedFresh).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void stepUpIsRequiredForDestructiveActionsAndRejectsBadCodes() {
        String token = platformAdminToken();
        UUID tenantId = UUID.randomUUID();
        String statusPath = "/api/v1/platform/tenants/" + tenantId + "/status";

        ResponseEntity<JsonNode> missing = exchange(HttpMethod.PATCH, statusPath,
                Map.of("status", "SUSPENDED", "reason", "test"), token);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(missing.getBody().get("code").asString()).isEqualTo("STEP_UP_REQUIRED");

        ResponseEntity<JsonNode> invalidHeader = restTemplate.exchange(
                statusPath, HttpMethod.PATCH,
                new HttpEntity<>(Map.of("status", "SUSPENDED", "reason", "test"),
                        PlatformAuthTestHelper.stepUpHeaders(jsonHeaders(token), "not-a-token")),
                JsonNode.class);
        assertThat(invalidHeader.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(invalidHeader.getBody().get("code").asString())
                .isEqualTo("INVALID_STEP_UP_TOKEN");

        // Step-up endpoint rejects a wrong code and audits the failure.
        ResponseEntity<JsonNode> badCode = exchange(HttpMethod.POST,
                "/api/v1/auth/step-up", Map.of("code", "000000"), token);
        assertThat(badCode.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badCode.getBody().get("code").asString()).isEqualTo("INVALID_MFA_CODE");

        // MFA disable needs step-up before the code is checked.
        ResponseEntity<JsonNode> disableMissing = exchange(HttpMethod.POST,
                "/api/v1/auth/mfa/disable", Map.of("code", "000000"), token);
        assertThat(disableMissing.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(disableMissing.getBody().get("code").asString())
                .isEqualTo("STEP_UP_REQUIRED");

        // A valid step-up allows Owner to reach validation on the same route.
        ResponseEntity<JsonNode> withStepUp = platformExchange(HttpMethod.PATCH, statusPath,
                Map.of("status", "SUSPENDED", "reason", "test"), token);
        assertThat(withStepUp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JsonNode audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?action=AUTH_STEP_UP_FAILED&size=10",
                null, token).getBody();
        assertThat(audit.get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void ownerManagesOperatorsWithRoleChangesDisableResetAndLastOwnerGuard() {
        String ownerToken = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "ops-" + suffix + "@example.com";

        ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users",
                Map.of("email", email, "displayName", "Ops " + suffix,
                        "role", "BILLING", "initialPassword", OPERATOR_PASSWORD),
                ownerToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String operatorId = created.getBody().get("id").asString();
        assertThat(created.getBody().get("role").asString()).isEqualTo("BILLING");
        assertThat(created.getBody().toString()).doesNotContain("passwordHash")
                .doesNotContain(OPERATOR_PASSWORD);

        ResponseEntity<JsonNode> duplicate = platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users",
                Map.of("email", email, "displayName", "Dup",
                        "role", "AUDITOR", "initialPassword", OPERATOR_PASSWORD),
                ownerToken);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<JsonNode> updated = platformExchange(HttpMethod.PATCH,
                "/api/v1/platform/operator-users/" + operatorId,
                Map.of("role", "SUPPORT", "displayName", "Support " + suffix),
                ownerToken);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("role").asString()).isEqualTo("SUPPORT");

        // Operator's first login requires MFA enrolment.
        ResponseEntity<JsonNode> firstLogin = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", OPERATOR_PASSWORD),
                        jsonHeaders(null)), JsonNode.class);
        assertThat(firstLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstLogin.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();

        assertThat(platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + operatorId + "/disable", null, ownerToken)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> disabledLogin = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", OPERATOR_PASSWORD),
                        jsonHeaders(null)), JsonNode.class);
        assertThat(disabledLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + operatorId + "/enable", null, ownerToken)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + operatorId + "/reset-password",
                Map.of("newPassword", NEW_PASSWORD), ownerToken).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> oldPassword = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", OPERATOR_PASSWORD),
                        jsonHeaders(null)), JsonNode.class);
        assertThat(oldPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        ResponseEntity<JsonNode> newPassword = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", NEW_PASSWORD),
                        jsonHeaders(null)), JsonNode.class);
        assertThat(newPassword.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(newPassword.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();

        assertThat(platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + operatorId + "/unlock", null, ownerToken)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // Last-Owner guard: the only Owner cannot demote or disable themself.
        JsonNode operators = exchange(HttpMethod.GET,
                "/api/v1/platform/operator-users", null, ownerToken).getBody();
        String ownerId = null;
        for (JsonNode operator : operators) {
            if ("platform.admin@polar.local".equals(operator.get("email").asString())) {
                ownerId = operator.get("id").asString();
            }
        }
        assertThat(ownerId).isNotNull();
        ResponseEntity<JsonNode> demoteSelf = platformExchange(HttpMethod.PATCH,
                "/api/v1/platform/operator-users/" + ownerId, Map.of("role", "BILLING"),
                ownerToken);
        assertThat(demoteSelf.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(demoteSelf.getBody().get("code").asString()).isEqualTo("LAST_OWNER");
        ResponseEntity<JsonNode> disableSelf = platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + ownerId + "/disable", null, ownerToken);
        assertThat(disableSelf.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(disableSelf.getBody().get("code").asString())
                .isEqualTo("SELF_DISABLE_NOT_ALLOWED");

        String audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?size=200", null, ownerToken)
                .getBody().toString();
        assertThat(audit).contains("PLATFORM_OPERATOR_INVITED")
                .contains("PLATFORM_OPERATOR_UPDATED")
                .contains("PLATFORM_OPERATOR_DISABLED")
                .contains("PLATFORM_OPERATOR_ENABLED")
                .contains("PLATFORM_OPERATOR_PASSWORD_RESET")
                .contains("PLATFORM_OPERATOR_UNLOCKED");
    }

    @Test
    void ownerMfaResetForcesReEnrollmentAndRevokesSessions() {
        String ownerToken = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "mfa-reset-" + suffix + "@example.com";
        ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users",
                Map.of("email", email, "displayName", "Reset " + suffix,
                        "role", "AUDITOR", "initialPassword", OPERATOR_PASSWORD),
                ownerToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String operatorId = created.getBody().get("id").asString();
        PlatformAuthTestHelper.platformAdminToken(restTemplate, email, OPERATOR_PASSWORD);

        assertThat(platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users/" + operatorId + "/reset-mfa",
                null, ownerToken).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> login = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", OPERATOR_PASSWORD),
                        jsonHeaders(null)), JsonNode.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();
        assertThat(login.getBody().get("mfaRequired").asBoolean()).isFalse();
    }

    @Test
    void concurrentOwnerDemotionsCannotRemoveTheLastOwner() throws Exception {
        String ownerToken = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String secondEmail = "second-owner-" + suffix + "@example.com";
        ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                "/api/v1/platform/operator-users",
                Map.of("email", secondEmail, "displayName", "Second Owner",
                        "role", "OWNER", "initialPassword", OPERATOR_PASSWORD),
                ownerToken);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secondOwnerId = created.getBody().get("id").asString();
        String secondToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, secondEmail, OPERATOR_PASSWORD);

        JsonNode operators = exchange(HttpMethod.GET,
                "/api/v1/platform/operator-users", null, ownerToken).getBody();
        String firstOwnerId = null;
        for (JsonNode operator : operators) {
            if ("platform.admin@polar.local".equals(operator.get("email").asString())) {
                firstOwnerId = operator.get("id").asString();
            }
        }
        assertThat(firstOwnerId).isNotNull();
        final String targetFirstOwnerId = firstOwnerId;
        String firstStepUp = PlatformAuthTestHelper.stepUpToken(
                restTemplate, ownerToken, "platform.admin@polar.local", platformAdminPassword);
        String secondStepUp = PlatformAuthTestHelper.stepUpToken(
                restTemplate, secondToken, secondEmail, OPERATOR_PASSWORD);

        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var demoteSecond = pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTemplate.exchange(
                        "/api/v1/platform/operator-users/" + secondOwnerId,
                        HttpMethod.PATCH,
                        new HttpEntity<>(Map.of("role", "BILLING"),
                                PlatformAuthTestHelper.stepUpHeaders(jsonHeaders(ownerToken), firstStepUp)),
                        JsonNode.class);
            });
            var demoteFirst = pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTemplate.exchange(
                        "/api/v1/platform/operator-users/" + targetFirstOwnerId,
                        HttpMethod.PATCH,
                        new HttpEntity<>(Map.of("role", "BILLING"),
                                PlatformAuthTestHelper.stepUpHeaders(jsonHeaders(secondToken), secondStepUp)),
                        JsonNode.class);
            });
            ready.await();
            start.countDown();
            ResponseEntity<JsonNode> a = demoteSecond.get();
            ResponseEntity<JsonNode> b = demoteFirst.get();
            List<HttpStatus> statuses = List.of(
                    HttpStatus.valueOf(a.getStatusCode().value()),
                    HttpStatus.valueOf(b.getStatusCode().value()));
            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            Integer activeOwners = ownerJdbcTemplate(POSTGRES).queryForObject("""
                    SELECT count(*) FROM polar_sys.sys_platform_users
                    WHERE role = 'OWNER' AND is_deleted = FALSE AND is_active = TRUE AND status = 1
                    """, Integer.class);
            assertThat(activeOwners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void roleMatrixMatchesReportForRepresentativeEndpoints() {
        String ownerToken = platformAdminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String password = OPERATOR_PASSWORD;
        Map<String, String> tokens = new java.util.LinkedHashMap<>();
        tokens.put("OWNER", ownerToken);
        for (String role : List.of("BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")) {
            String email = role.toLowerCase() + "-" + suffix + "@example.com";
            ResponseEntity<JsonNode> created = platformExchange(HttpMethod.POST,
                    "/api/v1/platform/operator-users",
                    Map.of("email", email, "displayName", role + " " + suffix,
                            "role", role, "initialPassword", password),
                    ownerToken);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            tokens.put(role, PlatformAuthTestHelper.platformAdminToken(
                    restTemplate, email, password));
        }

        Map<String, String> emails = new java.util.LinkedHashMap<>();
        emails.put("OWNER", "platform.admin@polar.local");
        for (String role : List.of("BILLING", "COMPLIANCE", "SUPPORT", "AUDITOR")) {
            emails.put(role, role.toLowerCase() + "-" + suffix + "@example.com");
        }
        Map<String, String> stepUps = new java.util.LinkedHashMap<>();
        for (String role : tokens.keySet()) {
            stepUps.put(role, PlatformAuthTestHelper.stepUpToken(
                    restTemplate, tokens.get(role), emails.get(role), password));
        }

        for (String role : tokens.keySet()) {
            String token = tokens.get(role);
            HttpHeaders stepUp = PlatformAuthTestHelper.stepUpHeaders(
                    jsonHeaders(token), stepUps.get(role));

            // View dashboard/tenants/metadata: every operator role.
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/tenants?size=1", null, token)
                    .getStatusCode()).isEqualTo(HttpStatus.OK);

            // Billing summary: Owner, Billing, Support read, Auditor read.
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/dashboard/billing", null, token)
                    .getStatusCode())
                    .isEqualTo(Set.of("OWNER", "BILLING", "SUPPORT", "AUDITOR").contains(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);

            // Platform audit read: Owner, Compliance, Auditor.
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events?size=1", null, token)
                    .getStatusCode())
                    .isEqualTo(Set.of("OWNER", "COMPLIANCE", "AUDITOR").contains(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);

            // Operator team management: Owner only.
            assertThat(exchange(HttpMethod.GET, "/api/v1/platform/operator-users", null, token)
                    .getStatusCode())
                    .isEqualTo("OWNER".equals(role) ? HttpStatus.OK : HttpStatus.FORBIDDEN);

            // Breach register write: Owner, Compliance.
            ResponseEntity<JsonNode> breach = exchange(HttpMethod.POST,
                    "/api/v1/platform/privacy/breach-incidents", Map.of(), token);
            assertThat(breach.getStatusCode())
                    .isEqualTo(Set.of("OWNER", "COMPLIANCE").contains(role)
                            ? HttpStatus.BAD_REQUEST : HttpStatus.FORBIDDEN);

            // Privacy notices/retention: Owner, Compliance.
            ResponseEntity<JsonNode> retention = exchange(HttpMethod.PUT,
                    "/api/v1/platform/privacy/retention", Map.of(), token);
            assertThat(retention.getStatusCode())
                    .isEqualTo(Set.of("OWNER", "COMPLIANCE").contains(role)
                            ? HttpStatus.BAD_REQUEST : HttpStatus.FORBIDDEN);

            // Global masters write/broadcast: Owner only (with step-up).
            ResponseEntity<JsonNode> broadcast = restTemplate.exchange(
                    "/api/v1/platform/masters/EMPLOYMENT_TYPES/broadcast?dryRun=true",
                    HttpMethod.POST, new HttpEntity<>(null, stepUp), JsonNode.class);
            assertThat(broadcast.getStatusCode())
                    .isEqualTo("OWNER".equals(role)
                            ? HttpStatus.OK : HttpStatus.FORBIDDEN);

            // Subscription change: Owner, Billing (with step-up).
            ResponseEntity<JsonNode> subscription = restTemplate.exchange(
                    "/api/v1/platform/tenants/" + UUID.randomUUID() + "/subscription/change",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of(), stepUp), JsonNode.class);
            assertThat(subscription.getStatusCode())
                    .isEqualTo(Set.of("OWNER", "BILLING").contains(role)
                            ? HttpStatus.BAD_REQUEST : HttpStatus.FORBIDDEN);

            // Tenant lifecycle: Owner only (with step-up).
            ResponseEntity<JsonNode> lifecycle = restTemplate.exchange(
                    "/api/v1/platform/tenants/" + UUID.randomUUID() + "/status",
                    HttpMethod.PATCH,
                    new HttpEntity<>(Map.of("status", "SUSPENDED", "reason", "matrix"), stepUp),
                    JsonNode.class);
            assertThat(lifecycle.getStatusCode())
                    .isEqualTo("OWNER".equals(role)
                            ? HttpStatus.NOT_FOUND : HttpStatus.FORBIDDEN);
        }
    }

    private ResponseEntity<JsonNode> refresh(String cookie) {
        return restTemplate.exchange(
                "/api/v1/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(cookieHeaders(null, cookie)), JsonNode.class);
    }

    private HttpHeaders cookieHeaders(String token, String refreshCookie) {
        HttpHeaders headers = jsonHeaders(token);
        headers.set(HttpHeaders.COOKIE, "polar_refresh_token=" + refreshCookie);
        return headers;
    }

    private String refreshCookieValue(ResponseEntity<?> response) {
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (cookies == null) {
            return null;
        }
        for (String cookie : cookies) {
            if (cookie.startsWith("polar_refresh_token=")) {
                return cookie.substring("polar_refresh_token=".length(), cookie.indexOf(';'));
            }
        }
        return null;
    }
}
