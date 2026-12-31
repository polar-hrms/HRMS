package com.polar.hrms.auth;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.auth.service.EmailCaptureService;
import com.polar.hrms.config.JwtProperties;
import com.polar.hrms.security.jwt.JwtService;
import com.polar.hrms.support.AbstractPostgresIT;
import com.polar.hrms.support.PlatformAuthTestHelper;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthFlowIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";
    private static final String NEW_PASSWORD = "NewStrongPass#2027";
    private static final String TEST_JWT_SECRET = "phase3-test-jwt-secret-0123456789abcdef";

    @Autowired
    private EmailCaptureService emailCaptureService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JsonMapper objectMapper;

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Test
    void loginIssuesAccessTokenAndSecureRefreshCookie() {
        Registered tenant = register("login");

        ResponseEntity<LoginResponse> response = login(tenant.email(), PASSWORD);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        LoginResponse body = response.getBody();
        assertThat(body.tokenType()).isEqualTo("Bearer");
        assertThat(body.expiresInSeconds()).isEqualTo(900);
        assertThat(body.tenantId()).isEqualTo(tenant.tenantId());
        assertThat(body.roles()).contains("TENANT_ADMIN");

        String setCookie = refreshSetCookie(response);
        assertThat(setCookie).contains("Path=/api/v1/auth");
        assertThat(setCookie).contains("Max-Age=604800");
        assertThat(setCookie).contains("HttpOnly");
        assertThat(setCookie).contains("SameSite=Strict");
        assertThat(setCookie).doesNotContain("Secure");

        String rawRefreshToken = refreshCookie(response);
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> tokenRow = owner.queryForMap(
                "SELECT token_hash, tenant_id, tenant_user_id, revoked_at "
                        + "FROM polar_auth.auth_refresh_tokens WHERE tenant_id = ?",
                tenant.tenantId());
        assertThat(tokenRow.get("token_hash").toString()).hasSize(64);
        assertThat(tokenRow.get("token_hash").toString()).isNotEqualTo(rawRefreshToken);
        assertThat(tokenRow.get("revoked_at")).isNull();

        JsonNode claims = decodePayload(body.accessToken());
        assertThat(claims.get("tenant_id").asString()).isEqualTo(tenant.tenantId().toString());
        assertThat(claims.get("roles").toString()).contains("TENANT_ADMIN");

        ResponseEntity<Map<String, Object>> me = getMe(body.accessToken(), null);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody()).containsEntry("email", tenant.email());
        assertThat(me.getBody()).containsEntry("tenantSlug", tenant.slug());
        assertThat(me.getBody()).containsEntry("emailVerified", true);
        assertThat((List<?>) me.getBody().get("permissions")).isNotEmpty();
    }

    @Test
    void loginRejectsUnverifiedEmail() {
        Registered tenant = register("unverified");
        setEmailVerified(tenant.tenantId(), tenant.email(), false);

        ResponseEntity<Map<String, Object>> response = exchangeMap(
                "/api/v1/auth/login",
                HttpMethod.POST,
                Map.of("email", tenant.email(), "password", PASSWORD));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).containsEntry("code", "EMAIL_NOT_VERIFIED");
    }

    @Test
    void refreshRotatesTokenAndReusedTokenRevokesAllSessions() {
        Registered tenant = register("rotate");
        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        String firstCookie = refreshCookie(login);

        ResponseEntity<Map<String, Object>> firstRefresh = refresh(firstCookie);
        assertThat(firstRefresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secondCookie = refreshCookie(firstRefresh);
        assertThat(secondCookie).isNotEqualTo(firstCookie);
        assertThat(firstRefresh.getBody()).containsKey("accessToken");

        // Reusing the rotated token is treated as theft and revokes every token
        // for the user, including the replacement token.
        ResponseEntity<Map<String, Object>> reuse = refresh(firstCookie);
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reuse.getBody()).containsEntry("code", "INVALID_REFRESH_TOKEN");

        ResponseEntity<Map<String, Object>> replacementAfterTheft = refresh(secondCookie);
        assertThat(replacementAfterTheft.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer active = owner.queryForObject(
                "SELECT COUNT(*) FROM polar_auth.auth_refresh_tokens "
                        + "WHERE tenant_id = ? AND revoked_at IS NULL",
                Integer.class,
                tenant.tenantId());
        assertThat(active).isZero();
    }

    @Test
    void logoutRevokesRefreshTokenAndClearsCookie() {
        Registered tenant = register("logout");
        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        String cookie = refreshCookie(login);

        ResponseEntity<Void> logout = restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(headers(login.getBody().accessToken(), cookie)),
                Void.class);

        assertThat(logout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(refreshSetCookie(logout)).contains("Max-Age=0");

        ResponseEntity<Map<String, Object>> refreshAfterLogout = refresh(cookie);
        assertThat(refreshAfterLogout.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void protectedEndpointsRequireAValidUnexpiredAccessToken() {
        assertThat(getMe(null, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe("not-a-jwt", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        JwtProperties expiredProperties = new JwtProperties();
        expiredProperties.setSecret(TEST_JWT_SECRET);
        expiredProperties.setIssuer("polar-hrms");
        expiredProperties.setAccessTtlMinutes(-5);
        String expiredToken = new JwtService(expiredProperties).issueAccessToken(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "expired@example.com",
                List.of("TENANT_ADMIN"),
                List.of("AUTH_LOGIN"),
                0L);

        ResponseEntity<Map<String, Object>> expired = getMe(expiredToken, null);
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void loginLocksAfterFiveFailuresForFifteenMinutes() {
        Registered tenant = register("lock");

        for (int attempt = 0; attempt < 5; attempt++) {
            ResponseEntity<Map<String, Object>> failed = exchangeMap(
                    "/api/v1/auth/login",
                    HttpMethod.POST,
                    Map.of("email", tenant.email(), "password", "WrongPass#2026"));
            assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        ResponseEntity<Map<String, Object>> locked = exchangeMap(
                "/api/v1/auth/login",
                HttpMethod.POST,
                Map.of("email", tenant.email(), "password", PASSWORD));

        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.LOCKED);
        assertThat(locked.getBody()).containsEntry("code", "ACCOUNT_LOCKED");
    }

    @Test
    void emailVerificationFlowMarksUserVerifiedAndTokenIsSingleUse() {
        Registered tenant = register("verify");
        String token = capturedToken(tenant.email(), "EMAIL_VERIFICATION");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String storedHash = owner.queryForObject(
                "SELECT token_hash FROM polar_auth.auth_email_verifications WHERE tenant_id = ?",
                String.class,
                tenant.tenantId());
        assertThat(storedHash).hasSize(64).isNotEqualTo(token);

        ResponseEntity<Void> verify = restTemplate.exchange(
                "/api/v1/auth/verify-email",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("token", token), headers(null, null)),
                Void.class);
        assertThat(verify.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Boolean emailVerified = owner.queryForObject(
                "SELECT email_verified FROM polar_tenant.tenant_users WHERE tenant_id = ?",
                Boolean.class,
                tenant.tenantId());
        assertThat(emailVerified).isTrue();

        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().emailVerified()).isTrue();

        ResponseEntity<Map<String, Object>> reuse = exchangeMap(
                "/api/v1/auth/verify-email",
                HttpMethod.POST,
                Map.of("token", token));
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(reuse.getBody()).containsEntry("code", "INVALID_TOKEN");
    }

    @Test
    void passwordResetChangesPasswordRevokesSessionsAndTokenIsSingleUse() {
        Registered tenant = register("reset");
        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        String oldRefreshCookie = refreshCookie(login);

        ResponseEntity<Void> forgot = restTemplate.exchange(
                "/api/v1/auth/forgot-password",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", tenant.email()), headers(null, null)),
                Void.class);
        assertThat(forgot.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        String resetToken = capturedToken(tenant.email(), "PASSWORD_RESET");

        ResponseEntity<Void> reset = restTemplate.exchange(
                "/api/v1/auth/reset-password",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("token", resetToken, "newPassword", NEW_PASSWORD),
                        headers(null, null)),
                Void.class);
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<Map<String, Object>> reusedReset = exchangeMap(
                "/api/v1/auth/reset-password",
                HttpMethod.POST,
                Map.of("token", resetToken, "newPassword", NEW_PASSWORD));
        assertThat(reusedReset.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(reusedReset.getBody()).containsEntry("code", "INVALID_TOKEN");

        assertThat(login(tenant.email(), PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login(tenant.email(), NEW_PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        assertThat(refresh(oldRefreshCookie).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> resetRow = owner.queryForMap(
                "SELECT used_at FROM polar_auth.auth_password_resets WHERE tenant_id = ?",
                tenant.tenantId());
        assertThat(resetRow.get("used_at")).isNotNull();
    }

    @Test
    void authEventsAreWrittenToTheAuditLog() {
        Registered tenant = register("audit");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);

        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_LOGIN_SUCCESS'",
                Integer.class, tenant.tenantId())).isEqualTo(1);

        assertThat(login(tenant.email(), "WrongPass#2026").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_LOGIN_FAILED'",
                Integer.class, tenant.tenantId())).isEqualTo(1);

        String metadata = owner.queryForObject(
                "SELECT safe_metadata::text FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_LOGIN_FAILED'",
                String.class, tenant.tenantId());
        assertThat(metadata).contains("BAD_PASSWORD").contains("identifierHash");
        assertThat(metadata).doesNotContain(tenant.email());

        String cookie = refreshCookie(login);
        ResponseEntity<Void> logout = restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(headers(login.getBody().accessToken(), cookie)),
                Void.class);
        assertThat(logout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_LOGOUT'",
                Integer.class, tenant.tenantId())).isEqualTo(1);

        restTemplate.exchange(
                "/api/v1/auth/forgot-password",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", tenant.email()), headers(null, null)),
                Void.class);
        String resetToken = capturedToken(tenant.email(), "PASSWORD_RESET");
        ResponseEntity<Void> reset = restTemplate.exchange(
                "/api/v1/auth/reset-password",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("token", resetToken, "newPassword", NEW_PASSWORD),
                        headers(null, null)),
                Void.class);
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_PASSWORD_RESET'",
                Integer.class, tenant.tenantId())).isEqualTo(1);

        // One wrong-password login already happened above; four more reach the
        // five-failure lockout threshold.
        for (int attempt = 0; attempt < 4; attempt++) {
            login(tenant.email(), "WrongPass#2026");
        }
        assertThat(login(tenant.email(), NEW_PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.LOCKED);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_LOCKED'",
                Integer.class, tenant.tenantId())).isEqualTo(1);
    }

    @Test
    void adminUnlockClearsLockoutAndIsAudited() {
        Registered tenant = register("unlock");
        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String adminToken = login.getBody().accessToken();

        for (int attempt = 0; attempt < 5; attempt++) {
            login(tenant.email(), "WrongPass#2026");
        }
        assertThat(login(tenant.email(), PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.LOCKED);

        ResponseEntity<Void> unlock = restTemplate.exchange(
                "/api/v1/auth/unlock",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", tenant.email()), headers(adminToken, null)),
                Void.class);
        assertThat(unlock.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(login(tenant.email(), PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_UNLOCKED'",
                Integer.class, tenant.tenantId())).isEqualTo(1);
    }

    @Test
    void resendVerificationSendsANewTokenAndIsThrottled() {
        Registered tenant = register("resend");
        setEmailVerified(tenant.tenantId(), tenant.email(), false);
        int before = emailCaptureService.find(tenant.email()).stream()
                .filter(captured -> captured.type().equals("EMAIL_VERIFICATION"))
                .toList().size();

        ResponseEntity<Void> first = restTemplate.exchange(
                "/api/v1/auth/resend-verification",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", tenant.email()), headers(null, null)),
                Void.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        List<EmailCaptureService.CapturedEmail> afterFirst = emailCaptureService
                .find(tenant.email()).stream()
                .filter(captured -> captured.type().equals("EMAIL_VERIFICATION"))
                .toList();
        assertThat(afterFirst).hasSize(before + 1);

        // A second request inside the cooldown window still returns 202 but
        // does not send another email.
        ResponseEntity<Void> second = restTemplate.exchange(
                "/api/v1/auth/resend-verification",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", tenant.email()), headers(null, null)),
                Void.class);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(emailCaptureService.find(tenant.email()).stream()
                .filter(captured -> captured.type().equals("EMAIL_VERIFICATION"))
                .toList()).hasSize(before + 1);

        // The newest token verifies the address, and a verified user gets no
        // further verification email.
        String newestToken = afterFirst.stream()
                .filter(captured -> captured.type().equals("EMAIL_VERIFICATION"))
                .findFirst()
                .orElseThrow()
                .token();
        ResponseEntity<Void> verify = restTemplate.exchange(
                "/api/v1/auth/verify-email",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("token", newestToken), headers(null, null)),
                Void.class);
        assertThat(verify.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Registered unknown = register("resend-unknown");
        ResponseEntity<Void> unknownResend = restTemplate.exchange(
                "/api/v1/auth/resend-verification",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", "missing-" + unknown.slug() + "@example.com"),
                        headers(null, null)),
                Void.class);
        assertThat(unknownResend.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    void forgotPasswordDoesNotRevealUnknownAccounts() {
        ResponseEntity<Void> response = restTemplate.exchange(
                "/api/v1/auth/forgot-password",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", "missing-" + UUID.randomUUID() + "@example.com"),
                        headers(null, null)),
                Void.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    void committedPlatformAdminCredentialIsDisabled() {
        ResponseEntity<LoginResponse> committed = login("polar@gmail.com", platformAdminPassword);
        assertThat(committed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Map<String, Object> row = owner.queryForMap(
                "SELECT email, password_hash FROM polar_sys.sys_platform_users "
                        + "WHERE platform_user_id = '00000000-0000-0000-0000-000000000301'");
        assertThat(row.get("email")).isEqualTo("platform.admin@polar.local");
        assertThat(row.get("password_hash"))
                .isNotEqualTo("$2a$12$eVQQqaOO9LFIiwCp7w5EyuoVISegQCE58kKKOGjx3FiIRtZakxHRa");
        assertThat(row.get("password_hash")).isNotEqualTo("CHANGE_ME_AT_RUNTIME");
    }

    @Test
    void platformAdminCanManageTenantsWhileTenantAdminIsForbidden() {
        Registered tenant = register("platform");
        ResponseEntity<LoginResponse> tenantLogin = login(tenant.email(), PASSWORD);

        ResponseEntity<Map<String, Object>> forbidden = restTemplate.exchange(
                "/api/v1/platform/tenants",
                HttpMethod.GET,
                new HttpEntity<>(headers(tenantLogin.getBody().accessToken(), null)),
                new ParameterizedTypeReference<>() {
                });
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // PADM-005: platform login requires real MFA enrolment + TOTP code.
        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);

        ResponseEntity<Map<String, Object>> me = getMe(platformToken, null);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("tenantId")).isNull();
        assertThat(me.getBody().get("roles").toString())
                .contains("PLATFORM_ADMIN")
                .contains("PLATFORM_OWNER");

        ResponseEntity<Map<String, Object>> tenants = restTemplate.exchange(
                "/api/v1/platform/tenants?page=0&size=5",
                HttpMethod.GET,
                new HttpEntity<>(headers(platformToken, null)),
                new ParameterizedTypeReference<>() {
                });
        assertThat(tenants.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenants.getBody()).containsKeys("content", "page", "size", "totalElements");

        ResponseEntity<Map<String, Object>> suspended = updateTenantStatus(
                tenant.tenantId(), "SUSPENDED", platformToken);
        assertThat(suspended.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) suspended.getBody().get("status")).shortValue()).isEqualTo((short) 2);

        assertThat(login(tenant.email(), PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<Map<String, Object>> activated = updateTenantStatus(
                tenant.tenantId(), "ACTIVE", platformToken);
        assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) activated.getBody().get("status")).shortValue()).isEqualTo((short) 1);

        assertThat(login(tenant.email(), PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void tenantHeaderCannotOverrideAuthenticatedJwtTenant() {
        Registered tenantA = register("header-a");
        Registered tenantB = register("header-b");
        String accessToken = login(tenantA.email(), PASSWORD).getBody().accessToken();

        ResponseEntity<Map<String, Object>> me = getMe(accessToken, tenantB.tenantId().toString());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody()).containsEntry("tenantId", tenantA.tenantId().toString());

        ResponseEntity<Map<String, Object>> unauthenticatedHeaderOnly =
                getMe(null, tenantB.tenantId().toString());
        assertThat(unauthenticatedHeaderOnly.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void authRefreshTokensAreIsolatedByRowLevelSecurity() {
        Registered tenantA = register("rls-a");
        Registered tenantB = register("rls-b");
        login(tenantA.email(), PASSWORD);
        login(tenantB.email(), PASSWORD);

        Integer withoutContext = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM polar_auth.auth_refresh_tokens", Integer.class);
        assertThat(withoutContext).isZero();

        Integer tenantACount = transactionCallback.executeInTenant(
                tenantA.tenantId(),
                () -> jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM polar_auth.auth_refresh_tokens", Integer.class));
        assertThat(tenantACount).isEqualTo(1);

        Integer tenantBCount = transactionCallback.executeInTenant(
                tenantB.tenantId(),
                () -> jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM polar_auth.auth_refresh_tokens", Integer.class));
        assertThat(tenantBCount).isEqualTo(1);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantBUserId = UUID.fromString(owner.queryForObject(
                "SELECT tenant_user_id::text FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND is_deleted = FALSE ORDER BY created_at LIMIT 1",
                String.class,
                tenantB.tenantId()));

        assertThatThrownBy(() -> transactionCallback.executeInTenant(
                tenantA.tenantId(),
                () -> {
                    entityManager.createNativeQuery("""
                                    INSERT INTO polar_auth.auth_refresh_tokens
                                        (tenant_id, tenant_user_id, token_hash, expires_at,
                                         created_by, updated_by)
                                    VALUES (?1, ?2, ?3, ?4, ?2, ?2)
                                    """)
                            .setParameter(1, tenantB.tenantId())
                            .setParameter(2, tenantBUserId)
                            .setParameter(3, UUID.randomUUID().toString())
                            .setParameter(4, Instant.now().plus(1, ChronoUnit.DAYS))
                            .executeUpdate();
                    return null;
                }))
                .satisfies(this::assertRlsViolation);
    }

    @Test
    void changeOwnPasswordRevokesOtherSessionsAndAudits() {
        Registered tenant = register("change-password");
        ResponseEntity<LoginResponse> login = login(tenant.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = login.getBody().accessToken();
        String oldRefreshCookie = refreshCookie(login);

        ResponseEntity<Map<String, Object>> wrong = exchangeMapWithToken(
                "/api/v1/auth/change-password",
                HttpMethod.POST,
                Map.of("currentPassword", "WrongPass#2026",
                        "newPassword", NEW_PASSWORD),
                token);
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrong.getBody()).containsEntry("code", "INVALID_CURRENT_PASSWORD");

        ResponseEntity<Map<String, Object>> weak = exchangeMapWithToken(
                "/api/v1/auth/change-password",
                HttpMethod.POST,
                Map.of("currentPassword", PASSWORD,
                        "newPassword", "weakpassword"),
                token);
        assertThat(weak.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(weak.getBody()).containsEntry("code", "WEAK_PASSWORD");

        ResponseEntity<Void> changed = restTemplate.exchange(
                "/api/v1/auth/change-password",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("currentPassword", PASSWORD,
                                "newPassword", NEW_PASSWORD),
                        headers(token, null)),
                Void.class);
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String newRefreshCookie = refreshCookie(changed);
        assertThat(newRefreshCookie).isNotBlank().isNotEqualTo(oldRefreshCookie);

        assertThat(refresh(newRefreshCookie).getStatusCode()).isEqualTo(HttpStatus.OK);
        // Reusing the revoked pre-change token now fails and revokes all
        // tokens for the account, as for any rotated token reuse.
        assertThat(refresh(oldRefreshCookie).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login(tenant.email(), PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login(tenant.email(), NEW_PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertThat(owner.queryForObject(
                "SELECT COUNT(*) FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'AUTH_PASSWORD_CHANGED'",
                Integer.class, tenant.tenantId())).isEqualTo(1);
        assertThat(emailCaptureService.find(tenant.email()).stream()
                .anyMatch(captured -> "PASSWORD_CHANGED".equals(captured.type()))).isTrue();
    }

    private ResponseEntity<Map<String, Object>> exchangeMapWithToken(
            String path, HttpMethod method, Object body, String token) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, headers(token, null)),
                new ParameterizedTypeReference<>() {
                });
    }

    private Registered register(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest request = new TenantRegistrationRequest(
                "Auth Org " + slug,
                slug,
                "hello-" + slug + "@example.com",
                "Auth Contact",
                "+91 90000 00000",
                "Auth Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> response = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(request, headers(null, null)),
                TenantRegistrationResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().verificationEmailStatus()).isEqualTo("SENT");
        // Most auth tests exercise post-verification behaviour. The dedicated
        // unverified-login test clears this flag again.
        setEmailVerified(response.getBody().tenantId(), email, true);
        return new Registered(response.getBody().tenantId(), slug, email);
    }

    private void setEmailVerified(UUID tenantId, String email, boolean verified) {
        ownerJdbcTemplate(POSTGRES).update("""
                UPDATE polar_tenant.tenant_users
                SET email_verified = ?
                WHERE tenant_id = ? AND lower(email) = lower(?)
                """, verified, tenantId, email);
    }

    private ResponseEntity<LoginResponse> login(String email, String password) {
        return restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", password), headers(null, null)),
                LoginResponse.class);
    }

    private ResponseEntity<Map<String, Object>> getMe(String accessToken, String tenantHeader) {
        HttpHeaders headers = headers(accessToken, null);
        if (tenantHeader != null) {
            headers.set("X-Tenant-ID", tenantHeader);
        }
        return restTemplate.exchange(
                "/api/v1/auth/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                new ParameterizedTypeReference<>() {
                });
    }

    private ResponseEntity<Map<String, Object>> refresh(String refreshCookie) {
        return restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(headers(null, refreshCookie)),
                new ParameterizedTypeReference<>() {
                });
    }

    private ResponseEntity<Map<String, Object>> updateTenantStatus(
            UUID tenantId, String status, String accessToken) {
        HttpHeaders requestHeaders = headers(accessToken, null);
        requestHeaders.set("X-Step-Up-Token",
                PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword));
        return restTemplate.exchange(
                "/api/v1/platform/tenants/" + tenantId + "/status",
                HttpMethod.PATCH,
                new HttpEntity<>(Map.of("status", status,
                        "reason", "Auth flow lifecycle reason"), requestHeaders),
                new ParameterizedTypeReference<>() {
                });
    }

    private ResponseEntity<Map<String, Object>> exchangeMap(
            String path, HttpMethod method, Object body) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, headers(null, null)),
                new ParameterizedTypeReference<>() {
                });
    }

    private HttpHeaders headers(String accessToken, String refreshCookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        if (refreshCookie != null) {
            headers.set(HttpHeaders.COOKIE, "polar_refresh_token=" + refreshCookie);
        }
        return headers;
    }

    private String refreshSetCookie(ResponseEntity<?> response) {
        List<String> setCookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).isNotNull();
        return setCookies.stream()
                .filter(value -> value.startsWith("polar_refresh_token="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing polar_refresh_token Set-Cookie header"));
    }

    private String refreshCookie(ResponseEntity<?> response) {
        String setCookie = refreshSetCookie(response);
        int separator = setCookie.indexOf(';');
        String pair = separator >= 0 ? setCookie.substring(0, separator) : setCookie;
        return pair.substring("polar_refresh_token=".length());
    }

    private String capturedToken(String email, String type) {
        return emailCaptureService.find(email).stream()
                .filter(captured -> captured.type().equals(type))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + type + " email captured for " + email))
                .token();
    }

    private JsonNode decodePayload(String jwt) {
        try {
            String payload = jwt.split("\\.")[1];
            byte[] decoded = Base64.getUrlDecoder().decode(payload);
            return objectMapper.readTree(new String(decoded, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new AssertionError("Unable to decode JWT payload", ex);
        }
    }

    private void assertRlsViolation(Throwable thrown) {
        Throwable root = thrown;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertThat(root.getMessage()).containsIgnoringCase("row-level security");
    }

    private record Registered(UUID tenantId, String slug, String email) {
    }
}
