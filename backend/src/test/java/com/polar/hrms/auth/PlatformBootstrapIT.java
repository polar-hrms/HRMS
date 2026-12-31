package com.polar.hrms.auth;

import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.dto.ChangePasswordRequest;
import com.polar.hrms.platform.service.PlatformAdminPasswordBootstrap;
import com.polar.hrms.support.PlatformAuthTestHelper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PADM-003: an in-app platform password change survives a restart; the
 * environment seed does not overwrite it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformBootstrapIT extends Phase9ITSupport {

    private static final String NEW_PASSWORD = "ChangedOwner#2026";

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

    @Autowired
    private PlatformAdminPasswordBootstrap bootstrap;

    @Test
    void changedPlatformPasswordIsNotOverwrittenByRestartBootstrap() {
        String ownerToken = PlatformAuthTestHelper.platformAdminToken(
                restTemplate, platformAdminPassword);

        ResponseEntity<JsonNode> changed = exchange(HttpMethod.POST,
                "/api/v1/auth/change-password",
                Map.of("currentPassword", platformAdminPassword,
                        "newPassword", NEW_PASSWORD),
                ownerToken);
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(changed.getHeaders().get("Set-Cookie")).isNotNull();

        // Simulate a process restart: the bootstrap runs again with the old
        // environment password still configured.
        bootstrap.run();

        ResponseEntity<JsonNode> oldLogin = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "platform.admin@polar.local",
                        "password", platformAdminPassword), jsonHeaders(null)),
                JsonNode.class);
        assertThat(oldLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> newLogin = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "platform.admin@polar.local",
                        "password", NEW_PASSWORD), jsonHeaders(null)),
                JsonNode.class);
        assertThat(newLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(newLogin.getBody().get("mfaRequired").asBoolean()).isTrue();

        ResponseEntity<JsonNode> audit = exchange(HttpMethod.GET,
                "/api/v1/platform/audit/events?action=AUTH_PASSWORD_CHANGED&size=10",
                null, ownerToken);
        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audit.getBody().get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
    }
}
