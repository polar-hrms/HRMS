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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoints.web.exposure.include=health,metrics,prometheus",
                "management.prometheus.metrics.export.enabled=true"
        })
@Testcontainers
class MetricsEndpointIT extends Phase9ITSupport {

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
    void prometheusEndpointExposesBusinessCounters() {
        Session admin = registerAndLogin("metrics");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin,
                "metrics-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Mia", "Metric");
        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance/check-in",
                Map.of(), employee.token()).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        triggerJob(admin, "AUTO_ABSENT_MARKER");

        ResponseEntity<String> response = restTemplate.exchange(
                "/actuator/prometheus",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(admin.token())),
                String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .contains("attendance_check_ins_total")
                .contains("leave_requests_approved_total")
                .contains("scheduled_job_runs_total");
    }

    @Test
    void prometheusRequiresAuthentication() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/actuator/prometheus",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders(null)),
                String.class);
        assertThat(response.getStatusCode()).isIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
    }
}
