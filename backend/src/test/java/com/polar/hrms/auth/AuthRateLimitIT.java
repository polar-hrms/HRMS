package com.polar.hrms.auth;

import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M1-06: authentication POST endpoints share the per-IP rate-limit filter.
 * The shared test profile disables rate limiting; this test enables it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthRateLimitIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
        registry.add("app.security.rate-limit.enabled", () -> "true");
    }

    @Test
    void resetPasswordBurstIsRateLimited() {
        for (int attempt = 0; attempt < 5; attempt++) {
            ResponseEntity<Map<String, Object>> response = post(
                    "/api/v1/auth/reset-password",
                    Map.of("token", "invalid-token", "newPassword", "NewStrongPass#2027"));
            assertThat(response.getStatusCode())
                    .as("reset-password attempt %s", attempt + 1)
                    .isNotEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        }
        ResponseEntity<Map<String, Object>> blocked = post(
                "/api/v1/auth/reset-password",
                Map.of("token", "invalid-token", "newPassword", "NewStrongPass#2027"));
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotNull();
        assertThat(blocked.getBody()).containsEntry("code", "RATE_LIMITED");
    }

    @Test
    void resendVerificationBurstIsRateLimited() {
        for (int attempt = 0; attempt < 2; attempt++) {
            ResponseEntity<Map<String, Object>> response = post(
                    "/api/v1/auth/resend-verification",
                    Map.of("email", "nobody@example.com"));
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        }
        ResponseEntity<Map<String, Object>> blocked = post(
                "/api/v1/auth/resend-verification",
                Map.of("email", "nobody@example.com"));
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotNull();
        assertThat(blocked.getBody()).containsEntry("code", "RATE_LIMITED");
    }

    private ResponseEntity<Map<String, Object>> post(String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(
                path,
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                new ParameterizedTypeReference<>() {
                });
    }
}
