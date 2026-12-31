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
 * Task 1 (default APP_PLATFORM_MFA_REQUIRED=true): a first-time platform
 * operator gets only a pending token after password login, completes MFA
 * enrollment, receives the full platform session in the verify response and
 * is challenged on the next login.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformMfaRequiredIT extends Phase9ITSupport {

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
    void firstTimeOperatorGetsPendingTokenThenFullSessionAfterEnrollment() {
        ResponseEntity<JsonNode> ownerLogin = post("/api/v1/auth/login",
                Map.of("email", OWNER_EMAIL, "password", platformAdminPassword), null);
        assertThat(ownerLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownerLogin.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();
        assertThat(roles(ownerLogin.getBody())).containsExactly("PLATFORM_MFA_PENDING");
        String ownerPending = ownerLogin.getBody().get("accessToken").asString();
        assertThat(get("/api/v1/platform/tenants?size=1", ownerPending).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        long step = TotpGenerator.timeStep(Instant.now());
        String ownerSecret = enroll(ownerPending);
        ResponseEntity<JsonNode> ownerVerified = verify(
                ownerPending, TotpGenerator.generateCode(ownerSecret, step - 1));
        assertThat(ownerVerified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(roles(ownerVerified.getBody())).contains("PLATFORM_ADMIN", "PLATFORM_OWNER");
        String ownerToken = ownerVerified.getBody().get("accessToken").asString();
        assertThat(ownerToken).isNotBlank();
        assertThat(extractRefreshCookie(ownerVerified)).isNotBlank();

        ResponseEntity<JsonNode> stepUp = post("/api/v1/auth/step-up",
                Map.of("code", TotpGenerator.generateCode(ownerSecret, step)), ownerToken);
        assertThat(stepUp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String stepUpToken = stepUp.getBody().get("stepUpToken").asString();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "first-login-" + suffix + "@example.com";
        HttpHeaders createHeaders = jsonHeaders(ownerToken);
        createHeaders.set("X-Step-Up-Token", stepUpToken);
        ResponseEntity<JsonNode> created = restTemplate.exchange(
                "/api/v1/platform/operator-users", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "email", email,
                        "displayName", "First Login " + suffix,
                        "role", "BILLING",
                        "initialPassword", OPERATOR_PASSWORD), createHeaders),
                JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> login = post("/api/v1/auth/login",
                Map.of("email", email, "password", OPERATOR_PASSWORD), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("mfaEnrollmentRequired").asBoolean()).isTrue();
        assertThat(login.getBody().get("mfaRequired").asBoolean()).isFalse();
        assertThat(roles(login.getBody())).containsExactly("PLATFORM_MFA_PENDING");
        assertThat(extractRefreshCookie(login)).isNull();
        String pendingToken = login.getBody().get("accessToken").asString();
        assertThat(pendingToken).isNotBlank();
        assertThat(get("/api/v1/platform/tenants?size=1", pendingToken).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        String secret = enroll(pendingToken);
        ResponseEntity<JsonNode> verified = verify(pendingToken,
                TotpGenerator.generateCode(secret, TotpGenerator.timeStep(Instant.now())));
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verified.getBody().get("enabled").asBoolean()).isTrue();
        assertThat(verified.getBody().get("recoveryCodes")).hasSize(8);
        assertThat(roles(verified.getBody())).contains("PLATFORM_BILLING");
        assertThat(roles(verified.getBody())).doesNotContain("PLATFORM_MFA_PENDING");
        String accessToken = verified.getBody().get("accessToken").asString();
        assertThat(accessToken).isNotBlank();
        String refreshCookie = extractRefreshCookie(verified);
        assertThat(refreshCookie).isNotBlank();

        ResponseEntity<JsonNode> me = get("/api/v1/auth/me", accessToken);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("mfaEnabled").asBoolean()).isTrue();
        assertThat(roles(me.getBody())).contains("PLATFORM_BILLING");
        assertThat(get("/api/v1/platform/tenants?size=1", accessToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> refreshed = restTemplate.exchange(
                "/api/v1/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(Map.of(), cookieHeaders(refreshCookie)), JsonNode.class);
        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshed.getBody().get("accessToken").asString()).isNotBlank();

        ResponseEntity<JsonNode> secondLogin = post("/api/v1/auth/login",
                Map.of("email", email, "password", OPERATOR_PASSWORD), null);
        assertThat(secondLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondLogin.getBody().get("mfaRequired").asBoolean()).isTrue();
        assertThat(secondLogin.getBody().get("accessToken").isNull()).isTrue();
        assertThat(secondLogin.getBody().get("mfaChallengeToken").asString()).isNotBlank();
    }

    private String enroll(String token) {
        ResponseEntity<JsonNode> enrolled = post("/api/v1/auth/mfa/enroll", null, token);
        assertThat(enrolled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(enrolled.getBody().get("otpauthUri").asString())
                .startsWith("otpauth://totp/");
        String secret = enrolled.getBody().get("secret").asString();
        assertThat(secret).isNotBlank();
        return secret;
    }

    private ResponseEntity<JsonNode> verify(String token, String code) {
        return post("/api/v1/auth/mfa/verify", Map.of("code", code), token);
    }

    private ResponseEntity<JsonNode> get(String path, String token) {
        return restTemplate.exchange(path, HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, Object body, String token) {
        Map<String, Object> payload = new HashMap<>();
        if (body instanceof Map<?, ?> map) {
            map.forEach((key, value) -> payload.put(String.valueOf(key), value));
        }
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(payload, jsonHeaders(token)), JsonNode.class);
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
