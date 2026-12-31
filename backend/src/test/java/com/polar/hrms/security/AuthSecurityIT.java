package com.polar.hrms.security;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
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

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthSecurityIT extends Phase9ITSupport {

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

    @Test
    void protectedEndpointsRejectMissingAndTamperedTokens() {
        ResponseEntity<JsonNode> missing = exchange(
                HttpMethod.GET, "/api/v1/employees", null, null);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> tampered = exchange(
                HttpMethod.GET, "/api/v1/employees", null, "not-a-jwt");
        assertThat(tampered.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void refreshCookieAloneCannotAuthorizeAStateChangingRequest() {
        Session admin = registerAndLogin("security-csrf");
        ResponseEntity<JsonNode> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", admin.email(), "password", PASSWORD), jsonHeaders(null)),
                JsonNode.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);

        String setCookie = login.getHeaders().getFirst("Set-Cookie");
        assertThat(setCookie)
                .contains("HttpOnly")
                .contains("SameSite=Strict")
                .contains("Path=/api/v1/auth");
        String refreshCookie = setCookie.split(";", 2)[0];

        ResponseEntity<JsonNode> withoutBearer = restTemplate.exchange(
                "/api/v1/employees",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("firstName", "Cross", "lastName", "Site",
                                "officialEmail", "csrf-" + admin.slug() + "@example.com",
                                "dateOfJoining", "2026-01-01"),
                        jsonHeadersWithCookie(refreshCookie)),
                JsonNode.class);
        assertThat(withoutBearer.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void listSearchTreatsSqlMetacharactersAsLiteralText() {
        Session admin = registerAndLogin("security-sqli");
        createEmployee(admin, "sqli-real-" + admin.slug() + "@example.com", "Rita", "Real");

        ResponseEntity<JsonNode> injected = exchange(
                HttpMethod.GET,
                "/api/v1/employees?q=%27%20OR%201%3D1--&size=50",
                null,
                admin.token());
        assertThat(injected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(injected.getBody().get("totalElements").asLong()).isZero();

        ResponseEntity<JsonNode> normal = exchange(
                HttpMethod.GET, "/api/v1/employees?q=sqli-real&size=50", null, admin.token());
        assertThat(normal.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(normal.getBody().get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void loginAttemptsStoreOnlyADeterministicKeyedHash() {
        Session admin = registerAndLogin("security-hash");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        // Start from a known empty table so earlier tests cannot contribute
        // hashes written for other identifiers.
        owner.update("delete from polar_auth.auth_login_attempts");

        for (int attempt = 0; attempt < 2; attempt++) {
            ResponseEntity<JsonNode> failed = restTemplate.exchange(
                    "/api/v1/auth/login",
                    HttpMethod.POST,
                    new HttpEntity<>(
                            Map.of("email", admin.email(), "password", "WrongPassword1!"),
                            jsonHeaders(null)),
                    JsonNode.class);
            assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        Integer legacyEmailColumn = owner.queryForObject(
                "select count(*) from information_schema.columns "
                        + "where table_schema = 'polar_auth' "
                        + "and table_name = 'auth_login_attempts' "
                        + "and column_name = 'email'",
                Integer.class);
        assertThat(legacyEmailColumn).isZero();

        List<String> hashes = owner.queryForList(
                "select email_hash from polar_auth.auth_login_attempts", String.class);
        assertThat(hashes)
                .hasSizeGreaterThanOrEqualTo(2)
                .allMatch(hash -> hash.matches("[0-9a-f]{64}"));
        // A deterministic hash is what keeps the lockout window query working.
        assertThat(hashes.stream().distinct().count()).isEqualTo(1L);
    }

    private org.springframework.http.HttpHeaders jsonHeadersWithCookie(String cookie) {
        org.springframework.http.HttpHeaders headers = jsonHeaders(null);
        headers.add("Cookie", cookie);
        return headers;
    }
}
