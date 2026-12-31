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
 * PADM-024: wrong-role callers get 401/403 on platform endpoints even with an
 * empty or malformed body; shared master reads remain available to tenants.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformAuthorizationIT extends Phase9ITSupport {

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
    void tenantCallersGetForbiddenBeforeBodyValidation() {
        Session tenant = registerAndLogin("authz-before-validation");
        UUID otherTenant = UUID.randomUUID();

        ResponseEntity<JsonNode> anonymous = exchange(
                HttpMethod.GET, "/api/v1/platform/tenants", null, null);
        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        Map<HttpMethod, String> emptyBodyWrites = Map.of(
                HttpMethod.PATCH, "/api/v1/platform/tenants/" + otherTenant + "/status",
                HttpMethod.POST, "/api/v1/platform/features");
        for (Map.Entry<HttpMethod, String> entry : emptyBodyWrites.entrySet()) {
            ResponseEntity<JsonNode> denied = exchange(
                    entry.getKey(), entry.getValue(), Map.of(), tenant.token());
            assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        ResponseEntity<JsonNode> malformed = restTemplate.exchange(
                "/api/v1/platform/subscription-plans",
                HttpMethod.POST,
                new HttpEntity<>("{not-json", jsonHeaders(tenant.token())),
                JsonNode.class);
        assertThat(malformed.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(exchange(HttpMethod.POST,
                "/api/v1/platform/tenants/" + otherTenant + "/offboard",
                Map.of(), tenant.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.PUT, "/api/v1/platform/privacy/retention",
                Map.of(), tenant.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.POST, "/api/v1/platform/masters/EMPLOYMENT_TYPES/broadcast",
                null, tenant.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/tenants", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/audit/events", null, tenant.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Shared global-master reads stay available to tenant administrators.
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/countries?size=1", null,
                tenant.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        String platformToken = platformAdminToken();
        assertThat(exchange(HttpMethod.GET, "/api/v1/platform/tenants?size=1", null,
                platformToken).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    protected String platformAdminToken() {
        return PlatformAuthTestHelper.platformAdminToken(restTemplate, platformAdminPassword);
    }
}
