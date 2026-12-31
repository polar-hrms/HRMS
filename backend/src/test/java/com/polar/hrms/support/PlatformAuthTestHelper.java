package com.polar.hrms.support;

import com.polar.hrms.auth.service.TotpGenerator;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PADM-005 test helper: real platform login, mandatory MFA enrolment with
 * generated TOTP codes, and step-up tokens. No auth bypass exists.
 */
public final class PlatformAuthTestHelper {

    private static final Map<String, PlatformState> STATES = new ConcurrentHashMap<>();

    private PlatformAuthTestHelper() {
    }

    public static String platformAdminToken(TestRestTemplate restTemplate, String password) {
        return platformAdminToken(restTemplate, "platform.admin@polar.local", password);
    }

    public static String platformAdminToken(
            TestRestTemplate restTemplate, String email, String password) {
        PlatformState state = STATES.computeIfAbsent(key(restTemplate, email),
                ignored -> new PlatformState());
        synchronized (state) {
            if (state.accessToken != null
                    && state.accessTokenExpiresAt.isAfter(Instant.now().plusSeconds(60))
                    && state.secret != null) {
                return state.accessToken;
            }
            ResponseEntity<JsonNode> login = post(restTemplate, "/api/v1/auth/login",
                    Map.of("email", email, "password", password), null);
            assertThat(login.getStatusCode()).as("platform login status").isEqualTo(HttpStatus.OK);
            JsonNode body = login.getBody();
            if (body.get("mfaRequired").asBoolean()) {
                assertThat(state.secret).as("MFA secret for existing platform enrolment").isNotNull();
                String code = nextTotp(state);
                ResponseEntity<JsonNode> completed = post(restTemplate,
                        "/api/v1/auth/mfa/challenge",
                        Map.of("challengeToken", body.get("mfaChallengeToken").asString(),
                                "code", code),
                        null);
                assertThat(completed.getStatusCode())
                        .as("platform MFA challenge status").isEqualTo(HttpStatus.OK);
                storeToken(state, completed.getBody());
                return state.accessToken;
            }
            if (body.get("mfaEnrollmentRequired").asBoolean()
                    || body.get("roles").toString().contains("PLATFORM_MFA_PENDING")) {
                String pendingToken = body.get("accessToken").asString();
                ResponseEntity<JsonNode> enrolled = post(restTemplate,
                        "/api/v1/auth/mfa/enroll", null, pendingToken);
                assertThat(enrolled.getStatusCode()).as("platform MFA enroll status")
                        .isEqualTo(HttpStatus.OK);
                state.secret = enrolled.getBody().get("secret").asString();
                long nowStep = TotpGenerator.timeStep(Instant.now());
                // Use the previous step at enrolment so the next login can use
                // the current step without waiting for a new 30-second window.
                long enrollStep = nowStep - 1;
                state.lastUsedStep = enrollStep;
                ResponseEntity<JsonNode> verified = post(restTemplate,
                        "/api/v1/auth/mfa/verify",
                        Map.of("code", TotpGenerator.generateCode(state.secret, enrollStep)),
                        pendingToken);
                assertThat(verified.getStatusCode()).as("platform MFA verify status")
                        .isEqualTo(HttpStatus.OK);
                state.recoveryCodes = new ArrayList<>();
                verified.getBody().get("recoveryCodes")
                        .forEach(node -> state.recoveryCodes.add(node.asString()));
                // Log in again now that MFA is confirmed; this issues the
                // rotating refresh cookie and the real role claims.
                ResponseEntity<JsonNode> secondLogin = post(restTemplate,
                        "/api/v1/auth/login",
                        Map.of("email", email, "password", password), null);
                assertThat(secondLogin.getBody().get("mfaRequired").asBoolean()).isTrue();
                ResponseEntity<JsonNode> completed = post(restTemplate,
                        "/api/v1/auth/mfa/challenge",
                        Map.of("challengeToken",
                                        secondLogin.getBody().get("mfaChallengeToken").asString(),
                                "code", nextTotp(state)),
                        null);
                assertThat(completed.getStatusCode())
                        .as("platform MFA challenge after enrolment").isEqualTo(HttpStatus.OK);
                storeToken(state, completed.getBody());
                return state.accessToken;
            }
            throw new AssertionError("Platform login did not require MFA enrolment");
        }
    }

    public static String stepUpToken(
            TestRestTemplate restTemplate, String password) {
        return stepUpToken(restTemplate, platformAdminToken(restTemplate, password),
                "platform.admin@polar.local", password);
    }

    /**
     * Performs a full password + second-factor login and returns the access
     * token and the rotating refresh cookie. Used by session/refresh tests.
     */
    public static LoginSession login(
            TestRestTemplate restTemplate, String email, String password) {
        PlatformState state = STATES.computeIfAbsent(key(restTemplate, email),
                ignored -> new PlatformState());
        synchronized (state) {
            if (state.secret == null) {
                platformAdminToken(restTemplate, email, password);
            }
            ResponseEntity<JsonNode> login = post(restTemplate, "/api/v1/auth/login",
                    Map.of("email", email, "password", password), null);
            assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(login.getBody().get("mfaRequired").asBoolean()).isTrue();
            String code;
            if (!state.recoveryCodes.isEmpty()) {
                code = state.recoveryCodes.remove(0);
            } else {
                code = nextTotp(state);
            }
            ResponseEntity<JsonNode> completed = post(restTemplate,
                    "/api/v1/auth/mfa/challenge",
                    Map.of("challengeToken", login.getBody().get("mfaChallengeToken").asString(),
                            "code", code),
                    null);
            assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
            storeToken(state, completed.getBody());
            List<String> setCookies = completed.getHeaders().get(HttpHeaders.SET_COOKIE);
            assertThat(setCookies).isNotNull();
            String rawCookie = setCookies.stream()
                    .filter(value -> value.startsWith("polar_refresh_token="))
                    .findFirst()
                    .orElseThrow();
            String cookieValue = rawCookie.substring(
                    "polar_refresh_token=".length(), rawCookie.indexOf(';'));
            return new LoginSession(state.accessToken, cookieValue, rawCookie);
        }
    }

    public record LoginSession(
            String accessToken,
            String refreshToken,
            String rawSetCookie) {
    }

    public static String stepUpToken(
            TestRestTemplate restTemplate,
            String accessToken,
            String email,
            String password) {
        PlatformState state = STATES.computeIfAbsent(key(restTemplate, email),
                ignored -> new PlatformState());
        synchronized (state) {
            if (state.stepUpToken != null
                    && state.stepUpIssuedAt.plusSeconds(240).isAfter(Instant.now())) {
                return state.stepUpToken;
            }
            if (state.secret == null) {
                platformAdminToken(restTemplate, email, password);
            }
            String code;
            if (state.recoveryCodes != null && !state.recoveryCodes.isEmpty()) {
                code = state.recoveryCodes.remove(0);
            } else {
                code = nextTotp(state);
            }
            ResponseEntity<JsonNode> response = post(restTemplate, "/api/v1/auth/step-up",
                    Map.of("code", code), accessToken);
            assertThat(response.getStatusCode()).as("step-up status").isEqualTo(HttpStatus.OK);
            state.stepUpToken = response.getBody().get("stepUpToken").asString();
            state.stepUpIssuedAt = Instant.now();
            return state.stepUpToken;
        }
    }

    public static void clearCache(TestRestTemplate restTemplate) {
        STATES.remove(key(restTemplate, "platform.admin@polar.local"));
    }

    public static HttpHeaders stepUpHeaders(HttpHeaders base, String stepUpToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(base);
        headers.set("X-Step-Up-Token", stepUpToken);
        return headers;
    }

    private static void storeToken(PlatformState state, JsonNode body) {
        state.accessToken = body.get("accessToken").asString();
        long ttl = body.get("expiresInSeconds").asLong();
        state.accessTokenExpiresAt = Instant.now().plusSeconds(Math.max(30, ttl));
    }

    private static String nextTotp(PlatformState state) {
        long target = Math.max(
                TotpGenerator.timeStep(Instant.now()), state.lastUsedStep + 1);
        while (TotpGenerator.timeStep(Instant.now()) < target - 1) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for TOTP step", ex);
            }
        }
        long step = Math.max(target, TotpGenerator.timeStep(Instant.now()));
        state.lastUsedStep = step;
        return TotpGenerator.generateCode(state.secret, step);
    }

    private static ResponseEntity<JsonNode> post(
            TestRestTemplate restTemplate, String path, Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        Map<String, Object> payload = body == null ? new HashMap<>() : null;
        return restTemplate.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body == null ? payload : body, headers), JsonNode.class);
    }

    private static String key(TestRestTemplate restTemplate, String email) {
        return restTemplate.getRootUri() + "|" + email;
    }

    private static final class PlatformState {
        private String secret;
        private long lastUsedStep = Long.MIN_VALUE / 2;
        private List<String> recoveryCodes = new ArrayList<>();
        private String accessToken;
        private Instant accessTokenExpiresAt = Instant.EPOCH;
        private String stepUpToken;
        private Instant stepUpIssuedAt = Instant.EPOCH;
    }
}
