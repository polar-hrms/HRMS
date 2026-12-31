package com.polar.hrms.exception;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the error contract: the 401 body is the documented envelope with
 * {@code UNAUTHORIZED}, every error body's correlation id equals the
 * {@code X-Request-Id} header, and a bad path variable is a 400 rather than a
 * 500 (API-004, BE-003, BE-004).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class GlobalErrorIT extends Phase9ITSupport {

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
    void unauthenticatedRequestReturnsDocumentedEnvelope() {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/employees", null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        JsonNode body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("code").asString()).isEqualTo("UNAUTHORIZED");
        assertThat(body.get("message").asString()).isNotBlank();

        String requestIdHeader = response.getHeaders().getFirst("X-Request-Id");
        assertThat(requestIdHeader).isNotBlank();
        assertThat(body.get("correlationId").asString()).isEqualTo(requestIdHeader);
    }

    @Test
    void suppliedRequestIdIsEchoedInTheBody() {
        org.springframework.http.HttpHeaders headers = jsonHeaders(null);
        headers.add("X-Request-Id", "it-correlation-0001");

        ResponseEntity<JsonNode> response = restTemplate.exchange(
                "/api/v1/employees",
                HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers),
                JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getFirst("X-Request-Id"))
                .isEqualTo("it-correlation-0001");
        assertThat(response.getBody().get("correlationId").asString())
                .isEqualTo("it-correlation-0001");
    }

    @Test
    void unknownScheduledJobIsAClientErrorNotAServerError() {
        Session admin = registerAndLogin("global-error");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST, "/api/v1/scheduler/jobs/nope/run", null, admin.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().get("correlationId").asString())
                .isEqualTo(response.getHeaders().getFirst("X-Request-Id"));
    }

    @Test
    void authorizationFailureBodyCarriesTheSameRequestId() {
        Session admin = registerAndLogin("global-error-employee");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin,
                "forbidden-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Fora", "Denied");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/employees", null, employee.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code").asString()).isEqualTo("FORBIDDEN");
        assertThat(response.getBody().get("correlationId").asString())
                .isEqualTo(response.getHeaders().getFirst("X-Request-Id"));
    }
}
