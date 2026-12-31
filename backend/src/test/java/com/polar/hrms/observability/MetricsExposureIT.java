package com.polar.hrms.observability;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-004: in the production model the management endpoints live on a separate
 * listener bound to loopback and are reachable without a bearer token so a
 * local Prometheus agent can scrape them. The flag is only safe with that
 * loopback binding; {@code docs/OPERATIONS.md} makes the pairing a deployment
 * precondition. This test proves the configured exposure behaviour.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoints.web.exposure.include=health,metrics,prometheus",
                "management.prometheus.metrics.export.enabled=true",
                "app.security.metrics-public=true"
        })
@Testcontainers
class MetricsExposureIT extends Phase9ITSupport {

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
    void metricsAreReachableWithoutABearerTokenInLoopbackMode() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/actuator/prometheus",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(null)),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("jvm_memory_used_bytes");
    }
}
