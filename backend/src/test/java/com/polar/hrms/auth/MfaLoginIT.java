package com.polar.hrms.auth;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.service.TotpGenerator;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class MfaLoginIT extends Phase9ITSupport {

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
    void enrolChallengeVerifyRefreshAndRecoveryCode() {
        Session admin = registerAndLogin("mfa-flow");
        Enrolled enrolled = enrolAndVerify(admin);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String storedSecret = owner.queryForObject("""
                SELECT c.secret_encrypted
                FROM polar_auth.auth_mfa_credentials c
                JOIN polar_tenant.tenant_users u ON u.tenant_user_id = c.owner_id
                WHERE lower(u.email) = lower(?) AND c.is_deleted = FALSE
                ORDER BY c.created_at DESC
                LIMIT 1
                """, String.class, admin.email());
        assertThat(storedSecret).isNotEqualTo(enrolled.secret());
        assertThat(storedSecret).doesNotContain(enrolled.secret());

        String storedRecoveryHash = owner.queryForObject("""
                SELECT rc.code_hash
                FROM polar_auth.auth_mfa_recovery_codes rc
                JOIN polar_auth.auth_mfa_credentials c
                  ON c.mfa_credential_id = rc.mfa_credential_id
                JOIN polar_tenant.tenant_users u ON u.tenant_user_id = c.owner_id
                WHERE lower(u.email) = lower(?) AND rc.is_deleted = FALSE
                LIMIT 1
                """, String.class, admin.email());
        assertThat(storedRecoveryHash).hasSize(64);
        assertThat(storedRecoveryHash)
                .isNotEqualTo(TotpGenerator.normalizeRecoveryCode(
                        enrolled.recoveryCodes().get(0)));

        ResponseEntity<JsonNode> login = loginJson(admin.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("mfaRequired").asBoolean()).isTrue();
        assertThat(login.getBody().get("accessToken").isNull()).isTrue();
        assertThat(login.getBody().get("mfaChallengeToken").asString()).isNotBlank();
        assertThat(login.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        String nextCode = codeForStep(enrolled.secret(), 1);
        ResponseEntity<JsonNode> challenged = challenge(
                login.getBody().get("mfaChallengeToken").asString(), nextCode);
        assertThat(challenged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(challenged.getBody().get("mfaRequired").asBoolean()).isFalse();
        String accessToken = challenged.getBody().get("accessToken").asString();
        assertThat(accessToken).isNotBlank();
        String refreshCookie = extractRefreshCookie(challenged);
        assertThat(refreshCookie).isNotBlank();

        ResponseEntity<JsonNode> me = restTemplate.exchange(
                "/api/v1/auth/me",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(accessToken)),
                JsonNode.class);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("email").asString()).isEqualTo(admin.email());

        HttpHeaders refreshHeaders = new HttpHeaders();
        refreshHeaders.setContentType(MediaType.APPLICATION_JSON);
        refreshHeaders.add(HttpHeaders.COOKIE, "polar_refresh_token=" + refreshCookie);
        ResponseEntity<JsonNode> refreshed = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(refreshHeaders),
                JsonNode.class);
        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshed.getBody().get("accessToken").asString()).isNotBlank();

        assertThat(auditCount(admin, "AUTH_MFA_ENROLLED")).isGreaterThanOrEqualTo(1);
        assertThat(auditCount(admin, "AUTH_MFA_VERIFIED")).isGreaterThanOrEqualTo(2);
    }

    @Test
    void wrongCodeLocksOutThePendingChallenge() {
        Session admin = registerAndLogin("mfa-lock");
        Enrolled enrolled = enrolAndVerify(admin);

        ResponseEntity<JsonNode> login = loginJson(admin.email(), PASSWORD);
        String challengeToken = login.getBody().get("mfaChallengeToken").asString();
        String validNext = codeForStep(enrolled.secret(), 1);
        String wrongCode = validNext.substring(0, 5)
                + (validNext.charAt(5) == '0' ? '1' : '0');

        for (int attempt = 1; attempt <= 4; attempt++) {
            ResponseEntity<JsonNode> rejected = challenge(challengeToken, wrongCode);
            assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(rejected.getBody().get("code").asString())
                    .isEqualTo("MFA_INVALID_CODE");
            assertThat(extractRefreshCookie(rejected)).isNull();
        }
        ResponseEntity<JsonNode> locked = challenge(challengeToken, wrongCode);
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.LOCKED);
        assertThat(locked.getBody().get("code").asString()).isEqualTo("ACCOUNT_LOCKED");

        ResponseEntity<JsonNode> stillLocked = challenge(challengeToken, validNext);
        assertThat(stillLocked.getStatusCode()).isEqualTo(HttpStatus.LOCKED);
    }

    @Test
    void recoveryCodeIsSingleUse() {
        Session admin = registerAndLogin("mfa-recovery");
        Enrolled enrolled = enrolAndVerify(admin);
        String recoveryCode = enrolled.recoveryCodes().get(0);

        String firstChallenge = loginJson(admin.email(), PASSWORD)
                .getBody().get("mfaChallengeToken").asString();
        ResponseEntity<JsonNode> first = challenge(firstChallenge, recoveryCode);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody().get("accessToken").asString()).isNotBlank();

        String secondChallenge = loginJson(admin.email(), PASSWORD)
                .getBody().get("mfaChallengeToken").asString();
        ResponseEntity<JsonNode> reused = challenge(secondChallenge, recoveryCode);
        assertThat(reused.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reused.getBody().get("code").asString()).isEqualTo("MFA_INVALID_CODE");

        ResponseEntity<JsonNode> withTotp = challenge(
                secondChallenge, codeForStep(enrolled.secret(), 1));
        assertThat(withTotp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(withTotp.getBody().get("accessToken").asString()).isNotBlank();
    }

    @Test
    void adminResetIsTenantScopedAndDisablesMfa() {
        Session first = registerAndLogin("mfa-reset-a");
        enrolAndVerify(first);
        Session second = registerAndLogin("mfa-reset-b");

        ResponseEntity<JsonNode> crossTenant = exchange(
                HttpMethod.POST,
                "/api/v1/auth/mfa/admin-reset",
                Map.of("email", first.email()),
                second.token());
        assertThat(crossTenant.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> reset = exchange(
                HttpMethod.POST,
                "/api/v1/auth/mfa/admin-reset",
                Map.of("email", first.email()),
                first.token());
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(auditCount(first, "AUTH_MFA_RESET")).isGreaterThanOrEqualTo(1);

        ResponseEntity<JsonNode> login = loginJson(first.email(), PASSWORD);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("mfaRequired").asBoolean()).isFalse();
        assertThat(login.getBody().get("accessToken").asString()).isNotBlank();
        assertThat(login.getHeaders().get(HttpHeaders.SET_COOKIE)).isNotNull();

    }

    @Test
    void platformAdminCanEnrolAndCompleteChallenge() {
        // PADM-005: MFA is mandatory. The first password login only issues a
        // pending token for enrolment and no platform session or refresh cookie.
        ResponseEntity<JsonNode> firstLogin =
                loginJson("platform.admin@polar.local", platformAdminPassword);
        assertThat(firstLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstLogin.getBody().get("mfaRequired").asBoolean()).isFalse();
        assertThat(firstLogin.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();
        assertThat(firstLogin.getBody().get("roles").toString())
                .contains("PLATFORM_MFA_PENDING");
        assertThat(firstLogin.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
        String platformToken = firstLogin.getBody().get("accessToken").asString();

        // The pending token cannot read platform data before MFA enrolment.
        ResponseEntity<JsonNode> blocked = exchange(
                HttpMethod.GET, "/api/v1/platform/tenants?size=1", null, platformToken);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blocked.getBody().get("code").asString()).isEqualTo("MFA_REQUIRED");

        ResponseEntity<JsonNode> enrolled = exchange(
                HttpMethod.POST, "/api/v1/auth/mfa/enroll", null, platformToken);
        assertThat(enrolled.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secret = enrolled.getBody().get("secret").asString();
        assertThat(secret).isNotBlank();

        ResponseEntity<JsonNode> verified = exchange(
                HttpMethod.POST,
                "/api/v1/auth/mfa/verify",
                Map.of("code", codeForStep(secret, -1)),
                platformToken);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verified.getBody().get("recoveryCodes")).hasSize(8);

        ResponseEntity<JsonNode> challengedLogin =
                loginJson("platform.admin@polar.local", platformAdminPassword);
        assertThat(challengedLogin.getBody().get("mfaRequired").asBoolean()).isTrue();
        assertThat(challengedLogin.getBody().get("accessToken").isNull()).isTrue();

        ResponseEntity<JsonNode> completed = challenge(
                challengedLogin.getBody().get("mfaChallengeToken").asString(),
                codeForStep(secret, 0));
        assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(completed.getBody().get("accessToken").asString()).isNotBlank();
        assertThat(completed.getBody().get("roles").toString())
                .contains("PLATFORM_ADMIN")
                .contains("PLATFORM_OWNER");
        assertThat(completed.getBody().get("tenantId").isNull()).isTrue();
        assertThat(completed.getBody().get("mfaEnrollmentRequired").asBoolean()).isFalse();
        assertThat(completed.getHeaders().get(HttpHeaders.SET_COOKIE)).isNotNull();
    }

    private Enrolled enrolAndVerify(Session session) {
        ResponseEntity<JsonNode> enrolled = exchange(
                HttpMethod.POST, "/api/v1/auth/mfa/enroll", null, session.token());
        assertThat(enrolled.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secret = enrolled.getBody().get("secret").asString();
        assertThat(secret).isNotBlank();
        assertThat(enrolled.getBody().get("otpauthUri").asString())
                .startsWith("otpauth://totp/");
        assertThat(enrolled.getBody().get("otpauthUri").asString()).contains("secret=" + secret);

        ResponseEntity<JsonNode> verified = exchange(
                HttpMethod.POST,
                "/api/v1/auth/mfa/verify",
                Map.of("code", codeForStep(secret, 0)),
                session.token());
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verified.getBody().get("enabled").asBoolean()).isTrue();
        java.util.List<String> codes = new java.util.ArrayList<>();
        verified.getBody().get("recoveryCodes").forEach(node -> codes.add(node.asString()));
        assertThat(codes).hasSize(8);
        return new Enrolled(secret, codes);
    }

    private ResponseEntity<JsonNode> loginJson(String email, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", password);
        return restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(body, jsonHeaders(null)),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> challenge(String challengeToken, String code) {
        Map<String, Object> body = new HashMap<>();
        body.put("challengeToken", challengeToken);
        body.put("code", code);
        return restTemplate.exchange(
                "/api/v1/auth/mfa/challenge",
                HttpMethod.POST,
                new HttpEntity<>(body, jsonHeaders(null)),
                JsonNode.class);
    }

    private String codeForStep(String secret, long offset) {
        return TotpGenerator.generateCode(
                secret, TotpGenerator.timeStep(Instant.now()) + offset);
    }

    private String extractRefreshCookie(ResponseEntity<?> response) {
        java.util.List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (cookies == null) {
            return null;
        }
        Pattern pattern = Pattern.compile("polar_refresh_token=([^;]+)");
        for (String cookie : cookies) {
            Matcher matcher = pattern.matcher(cookie);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }

    private record Enrolled(String secret, java.util.List<String> recoveryCodes) {
    }
}
