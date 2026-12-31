package com.polar.hrms.auth;

import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M1-04: active session list, single revoke, revoke-all and isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthSessionsIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Test
    void listsAndRevokesOwnSessionsAndRevokesAllOthers() {
        Registered tenant = register("sessions");
        Login loginA = login(tenant.email());
        Login loginB = login(tenant.email());
        Login loginC = login(tenant.email());

        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/auth/sessions", null, loginA.token(), loginA.refreshCookie());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().size()).isEqualTo(3);
        assertThat(list.getBody().valueStream().filter(item ->
                item.get("current").asBoolean()).count()).isEqualTo(1);
        ResponseEntity<JsonNode> listB = exchange(HttpMethod.GET,
                "/api/v1/auth/sessions", null, loginB.token(), loginB.refreshCookie());
        String sessionB = listB.getBody().valueStream()
                .filter(item -> item.get("current").asBoolean())
                .findFirst().orElseThrow().get("sessionId").asString();

        // Revoke one other session; its refresh fails 401 while current stays alive.
        ResponseEntity<Void> revoked = restTemplate.exchange(
                "/api/v1/auth/sessions/" + sessionB, HttpMethod.DELETE,
                new HttpEntity<>(headers(loginA.token(), null)), Void.class);
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(refresh(loginB.refreshCookie()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refresh(loginA.refreshCookie()).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        // Revoke-all kills other sessions and returns a fresh current cookie.
        ResponseEntity<Void> revokedAll = restTemplate.exchange(
                "/api/v1/auth/sessions/revoke-all", HttpMethod.POST,
                new HttpEntity<>(headers(loginA.token(), loginA.refreshCookie())), Void.class);
        assertThat(revokedAll.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String newCookie = refreshCookie(revokedAll);
        assertThat(newCookie).isNotBlank().isNotEqualTo(loginA.refreshCookie());
        assertThat(refresh(newCookie).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refresh(loginC.refreshCookie()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        // Another tenant cannot see or revoke tenant A's session.
        Registered other = register("sessions-other");
        Login otherLogin = login(other.email());
        ResponseEntity<JsonNode> otherList = exchange(HttpMethod.GET,
                "/api/v1/auth/sessions", null, otherLogin.token(), otherLogin.refreshCookie());
        assertThat(otherList.getBody().size()).isEqualTo(1);
        assertThat(otherList.getBody().valueStream().anyMatch(item ->
                sessionB.equals(item.get("sessionId").asString()))).isFalse();
        ResponseEntity<JsonNode> crossRevoke = exchange(HttpMethod.DELETE,
                "/api/v1/auth/sessions/" + sessionB, null, otherLogin.token(), null);
        assertThat(crossRevoke.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer audits = owner.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'AUTH_SESSION_REVOKED'
                """, Integer.class, tenant.tenantId());
        assertThat(audits).isGreaterThanOrEqualTo(2);
    }

    private Registered register(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest request = new TenantRegistrationRequest(
                "Session Org " + slug, slug, "hello-" + slug + "@example.com",
                "Session Contact", "+91 90000 00000", "Session Admin", email, PASSWORD);
        ResponseEntity<TenantRegistrationResponse> response = restTemplate.exchange(
                "/api/v1/auth/register", HttpMethod.POST,
                new HttpEntity<>(request, headers(null, null)),
                TenantRegistrationResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID tenantId = response.getBody().tenantId();
        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_tenant.tenant_users SET email_verified = TRUE "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                tenantId, email);
        return new Registered(tenantId, email);
    }

    private Login login(String email) {
        ResponseEntity<LoginResponse> response = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD),
                        headers(null, null)),
                LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new Login(response.getBody().accessToken(), refreshCookie(response));
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, Object body, String token, String refreshCookie) {
        return restTemplate.exchange(path, method,
                new HttpEntity<>(body, headers(token, refreshCookie)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> refresh(String refreshCookie) {
        return restTemplate.exchange("/api/v1/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(headers(null, refreshCookie)), JsonNode.class);
    }

    private HttpHeaders headers(String token, String refreshCookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        if (refreshCookie != null) {
            headers.set(HttpHeaders.COOKIE, "polar_refresh_token=" + refreshCookie);
        }
        return headers;
    }

    private String refreshCookie(ResponseEntity<?> response) {
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(cookies).isNotNull();
        String setCookie = cookies.stream()
                .filter(value -> value.startsWith("polar_refresh_token="))
                .findFirst().orElseThrow();
        int separator = setCookie.indexOf(';');
        String pair = separator >= 0 ? setCookie.substring(0, separator) : setCookie;
        return pair.substring("polar_refresh_token=".length());
    }

    private record Registered(UUID tenantId, String email) {
    }

    private record Login(String token, String refreshCookie) {
    }
}
