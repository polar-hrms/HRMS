package com.polar.hrms.auth;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.service.TotpGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 1: APP_PLATFORM_MFA_REQUIRED=false lets platform operators sign in with
 * their password, keeps enrolled accounts challenged, and uses the password
 * for step-up.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.platform.mfa-required=false")
@Testcontainers
class PlatformMfaOptionalIT extends Phase9ITSupport {

    private static final String OWNER_EMAIL = "platform.admin@polar.local";
    private static final String OPERATOR_PASSWORD = "StrongPass#2026";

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
    void bootstrapOwnerSignsInWithoutMfaWritesStartupAuditAndCanRefresh() {
        ResponseEntity<JsonNode> login = post("/api/v1/auth/login",
                Map.of("email", OWNER_EMAIL, "password", platformAdminPassword), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = login.getBody();
        assertThat(body.get("mfaRequired").asBoolean()).isFalse();
        assertThat(body.get("mfaEnrollmentRequired").asBoolean()).isFalse();
        assertThat(roles(body)).contains("PLATFORM_ADMIN", "PLATFORM_OWNER");
        String accessToken = body.get("accessToken").asString();
        assertThat(accessToken).isNotBlank();
        String refreshCookie = extractRefreshCookie(login);
        assertThat(refreshCookie).isNotBlank();

        ResponseEntity<JsonNode> me = get("/api/v1/auth/me", accessToken);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("mfaEnabled").asBoolean()).isFalse();

        assertThat(get("/api/v1/platform/tenants?size=1", accessToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> refreshed = restTemplate.exchange(
                "/api/v1/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(Map.of(), cookieHeaders(refreshCookie)), JsonNode.class);
        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshed.getBody().get("accessToken").asString()).isNotBlank();

        ResponseEntity<JsonNode> audit = get(
                "/api/v1/platform/audit/events?action=PLATFORM_MFA_OPTIONAL&size=10",
                accessToken);
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audit.getBody().get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
        boolean found = false;
        for (JsonNode event : audit.getBody().get("content")) {
            if ("PLATFORM_MFA_OPTIONAL".equals(event.get("action").asString())) {
                found = true;
                assertThat(event.get("actorType").asString()).isEqualTo("SYSTEM");
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void freshOperatorGetsAssignedRoleRefreshCookieAndPasswordStepUp() {
        ResponseEntity<JsonNode> ownerLogin = post("/api/v1/auth/login",
                Map.of("email", OWNER_EMAIL, "password", platformAdminPassword), null);
        String ownerToken = ownerLogin.getBody().get("accessToken").asString();

        ResponseEntity<JsonNode> ownerStepUp = post("/api/v1/auth/step-up",
                Map.of("password", platformAdminPassword), ownerToken);
        assertThat(ownerStepUp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String ownerStepUpToken = ownerStepUp.getBody().get("stepUpToken").asString();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "billing-" + suffix + "@example.com";
        HttpHeaders createHeaders = jsonHeaders(ownerToken);
        createHeaders.set("X-Step-Up-Token", ownerStepUpToken);
        ResponseEntity<JsonNode> created = restTemplate.exchange(
                "/api/v1/platform/operator-users", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "email", email,
                        "displayName", "Billing " + suffix,
                        "role", "BILLING",
                        "initialPassword", OPERATOR_PASSWORD), createHeaders),
                JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> login = post("/api/v1/auth/login",
                Map.of("email", email, "password", OPERATOR_PASSWORD), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = login.getBody();
        assertThat(body.get("mfaRequired").asBoolean()).isFalse();
        assertThat(body.get("mfaEnrollmentRequired").asBoolean()).isFalse();
        assertThat(roles(body)).contains("PLATFORM_BILLING");
        assertThat(roles(body)).doesNotContain("PLATFORM_MFA_PENDING");
        String token = body.get("accessToken").asString();
        assertThat(token).isNotBlank();
        assertThat(extractRefreshCookie(login)).isNotBlank();

        assertThat(get("/api/v1/platform/tenants?size=1", token).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(get("/api/v1/auth/me", token).getBody().get("mfaEnabled").asBoolean())
                .isFalse();
        // Billing cannot create global masters (Owner only).
        assertThat(post("/api/v1/platform/countries",
                Map.of("code", "ZZ", "name", "Zedland"), token).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> missing = post("/api/v1/auth/step-up",
                Map.of("code", "000000"), token);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missing.getBody().get("code").asString()).isEqualTo("PASSWORD_REQUIRED");

        ResponseEntity<JsonNode> wrong = post("/api/v1/auth/step-up",
                Map.of("password", "WrongPassword#2026"), token);
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrong.getBody().get("code").asString())
                .isEqualTo("INVALID_STEP_UP_PASSWORD");

        ResponseEntity<JsonNode> stepUp = post("/api/v1/auth/step-up",
                Map.of("password", OPERATOR_PASSWORD), token);
        assertThat(stepUp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stepUp.getBody().get("stepUpToken").asString()).isNotBlank();
    }

    @Test
    void enrolledOperatorIsStillChallengedAndStepUpRequiresCode() {
        ResponseEntity<JsonNode> ownerLogin = post("/api/v1/auth/login",
                Map.of("email", OWNER_EMAIL, "password", platformAdminPassword), null);
        String ownerToken = ownerLogin.getBody().get("accessToken").asString();
        ResponseEntity<JsonNode> ownerStepUp = post("/api/v1/auth/step-up",
                Map.of("password", platformAdminPassword), ownerToken);
        String ownerStepUpToken = ownerStepUp.getBody().get("stepUpToken").asString();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "enrolled-" + suffix + "@example.com";
        HttpHeaders createHeaders = jsonHeaders(ownerToken);
        createHeaders.set("X-Step-Up-Token", ownerStepUpToken);
        ResponseEntity<JsonNode> created = restTemplate.exchange(
                "/api/v1/platform/operator-users", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "email", email,
                        "displayName", "Enrolled " + suffix,
                        "role", "AUDITOR",
                        "initialPassword", OPERATOR_PASSWORD), createHeaders),
                JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String token = post("/api/v1/auth/login",
                Map.of("email", email, "password", OPERATOR_PASSWORD), null)
                .getBody().get("accessToken").asString();

        ResponseEntity<JsonNode> enroll = post("/api/v1/auth/mfa/enroll", null, token);
        assertThat(enroll.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secret = enroll.getBody().get("secret").asString();
        long nowStep = TotpGenerator.timeStep(Instant.now());
        long enrollStep = nowStep - 1;
        ResponseEntity<JsonNode> verified = post("/api/v1/auth/mfa/verify",
                Map.of("code", TotpGenerator.generateCode(secret, enrollStep)), token);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verified.getBody().get("enabled").asBoolean()).isTrue();
        List<String> recoveryCodes = new ArrayList<>();
        verified.getBody().get("recoveryCodes").forEach(node -> recoveryCodes.add(node.asString()));
        assertThat(recoveryCodes).hasSize(8);

        ResponseEntity<JsonNode> login = post("/api/v1/auth/login",
                Map.of("email", email, "password", OPERATOR_PASSWORD), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("mfaRequired").asBoolean()).isTrue();
        assertThat(login.getBody().get("accessToken").isNull()).isTrue();
        assertThat(login.getBody().get("mfaChallengeToken").asString()).isNotBlank();
        assertThat(login.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        ResponseEntity<JsonNode> challenged = post("/api/v1/auth/mfa/challenge",
                Map.of("challengeToken", login.getBody().get("mfaChallengeToken").asString(),
                        "code", TotpGenerator.generateCode(secret, nowStep)),
                null);
        assertThat(challenged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(roles(challenged.getBody())).contains("PLATFORM_AUDITOR");
        String challengedToken = challenged.getBody().get("accessToken").asString();
        assertThat(challengedToken).isNotBlank();
        assertThat(extractRefreshCookie(challenged)).isNotBlank();

        ResponseEntity<JsonNode> passwordStepUp = post("/api/v1/auth/step-up",
                Map.of("password", OPERATOR_PASSWORD), challengedToken);
        assertThat(passwordStepUp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(passwordStepUp.getBody().get("code").asString())
                .isEqualTo("INVALID_MFA_CODE");

        ResponseEntity<JsonNode> codeStepUp = post("/api/v1/auth/step-up",
                Map.of("code", TotpGenerator.generateCode(secret, nowStep + 1)),
                challengedToken);
        assertThat(codeStepUp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(codeStepUp.getBody().get("stepUpToken").asString()).isNotBlank();
    }

    private ResponseEntity<JsonNode> get(String path, String token) {
        return restTemplate.exchange(path, HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, Object body, String token) {
        Map<String, Object> payload = body == null ? Map.of() : castBody(body);
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(payload, jsonHeaders(token)), JsonNode.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castBody(Object body) {
        if (body instanceof Map<?, ?> map) {
            Map<String, Object> result = new HashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), value));
            return result;
        }
        throw new IllegalArgumentException("Body must be a map");
    }

    private HttpHeaders cookieHeaders(String refreshCookie) {
        HttpHeaders headers = jsonHeaders(null);
        headers.add(HttpHeaders.COOKIE, "polar_refresh_token=" + refreshCookie);
        return headers;
    }

    private List<String> roles(JsonNode body) {
        List<String> roles = new ArrayList<>();
        body.get("roles").forEach(node -> roles.add(node.asString()));
        return roles;
    }

    private String extractRefreshCookie(ResponseEntity<?> response) {
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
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
}
