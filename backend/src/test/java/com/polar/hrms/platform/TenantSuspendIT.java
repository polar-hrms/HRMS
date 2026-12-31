package com.polar.hrms.platform;

import com.polar.hrms.support.PlatformAuthTestHelper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.support.AbstractPostgresIT;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M2-01: suspending a tenant invalidates already-issued access tokens on
 * the next request without affecting other tenants.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TenantSuspendIT extends AbstractPostgresIT {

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

    @Autowired
    private JsonMapper objectMapper;

    @Test
    void accessTokenIsRejectedImmediatelyAfterSuspend() {
        Registered tenantA = register("suspend-a");
        Registered tenantB = register("suspend-b");
        String tokenA = login(tenantA.email(), PASSWORD).getBody().accessToken();
        String tokenB = login(tenantB.email(), PASSWORD).getBody().accessToken();

        assertThat(sessionEpochClaim(tokenB)).isZero();
        assertThat(getMe(tokenA).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getMe(tokenB).getStatusCode()).isEqualTo(HttpStatus.OK);

        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);
        assertThat(updateTenantStatus(tenantA.tenantId(), "SUSPENDED", platformToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> rejected = getMe(tokenA);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rejected.getBody()).containsEntry("code", "TOKEN_REVOKED");
        assertThat(rejected.getBody()).containsKey("correlationId");

        // Another tenant keeps working while tenant A is suspended.
        assertThat(getMe(tokenB).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Reactivation bumps the epoch again; pre-suspension tokens stay invalid.
        assertThat(updateTenantStatus(tenantA.tenantId(), "ACTIVE", platformToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(getMe(tokenA).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        String freshTokenA = login(tenantA.email(), PASSWORD).getBody().accessToken();
        assertThat(sessionEpochClaim(freshTokenA)).isEqualTo(2L);
        assertThat(getMe(freshTokenA).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void statusChangeRequiresReasonAndSameStatusIsIdempotent() {
        Registered tenant = register("status-idem");
        String platformToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);

        HttpHeaders stepUpHeaders = headers(platformToken);
        stepUpHeaders.set("X-Step-Up-Token",
                PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword));
        ResponseEntity<Map<String, Object>> missingReason = restTemplate.exchange(
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/status",
                HttpMethod.PATCH,
                new HttpEntity<>(Map.of("status", "SUSPENDED"), stepUpHeaders),
                new ParameterizedTypeReference<>() {
                });
        assertThat(missingReason.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(updateTenantStatus(tenant.tenantId(), "SUSPENDED", platformToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(updateTenantStatus(tenant.tenantId(), "SUSPENDED", platformToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<List<Map<String, Object>>> history = restTemplate.exchange(
                "/api/v1/platform/tenants/" + tenant.tenantId() + "/status-history",
                HttpMethod.GET,
                new HttpEntity<>(headers(platformToken)),
                new ParameterizedTypeReference<>() {
                });
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Registration writes the first row; the repeated suspend adds none.
        assertThat(history.getBody()).hasSize(2);
        assertThat(history.getBody().get(1)).containsEntry("changedReason", "Lifecycle test reason");

        ResponseEntity<Map<String, Object>> audit = restTemplate.exchange(
                "/api/v1/platform/audit/events?action=TENANT_SUSPENDED&size=50",
                HttpMethod.GET,
                new HttpEntity<>(headers(platformToken)),
                new ParameterizedTypeReference<>() {
                });
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audit.getBody().toString()).contains(tenant.tenantId().toString());
    }

    private long sessionEpochClaim(String token) {
        try {
            String payload = token.split("\\.")[1];
            byte[] decoded = Base64.getUrlDecoder().decode(payload);
            JsonNode node = objectMapper.readTree(new String(decoded, StandardCharsets.UTF_8));
            return node.get("session_epoch").asLong();
        } catch (Exception ex) {
            throw new AssertionError("Unable to decode JWT payload", ex);
        }
    }

    private Registered register(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest request = new TenantRegistrationRequest(
                "Suspend Org " + slug,
                slug,
                "hello-" + slug + "@example.com",
                "Suspend Contact",
                "+91 90000 00000",
                "Suspend Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> response = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(request, headers(null)),
                TenantRegistrationResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_tenant.tenant_users SET email_verified = TRUE "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                response.getBody().tenantId(),
                email);
        return new Registered(response.getBody().tenantId(), slug, email);
    }

    private ResponseEntity<LoginResponse> login(String email, String password) {
        return restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", password), headers(null)),
                LoginResponse.class);
    }

    private ResponseEntity<Map<String, Object>> getMe(String accessToken) {
        return restTemplate.exchange(
                "/api/v1/auth/me",
                HttpMethod.GET,
                new HttpEntity<>(headers(accessToken)),
                new ParameterizedTypeReference<>() {
                });
    }

    private ResponseEntity<Map<String, Object>> updateTenantStatus(
            UUID tenantId, String status, String accessToken) {
        HttpHeaders requestHeaders = headers(accessToken);
        requestHeaders.set("X-Step-Up-Token",
                PlatformAuthTestHelper.stepUpToken(restTemplate, platformAdminPassword));
        return restTemplate.exchange(
                "/api/v1/platform/tenants/" + tenantId + "/status",
                HttpMethod.PATCH,
                new HttpEntity<>(Map.of("status", status,
                        "reason", "Lifecycle test reason"), requestHeaders),
                new ParameterizedTypeReference<>() {
                });
    }

    private HttpHeaders headers(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    private record Registered(UUID tenantId, String slug, String email) {
    }
}
