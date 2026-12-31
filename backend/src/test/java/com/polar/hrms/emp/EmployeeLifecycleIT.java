package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-08: destructive DELETE is allowed only for INACTIVE or TERMINATED
 * employees and remains tenant-scoped and login-revoking.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeLifecycleIT extends Phase9ITSupport {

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
    void deleteActiveEmployeeIsRejected() {
        Session admin = registerAndLogin("emp-lifecycle");
        String email = "lifecycle-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Ada", "Lifecycle");
        String basePath = "/api/v1/employees/" + employeeId;

        ResponseEntity<JsonNode> activeDelete = exchange(
                HttpMethod.DELETE, basePath, null, admin.token());
        assertThat(activeDelete.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(activeDelete.getBody().get("code").asString())
                .isEqualTo("EMPLOYEE_STATUS_TRANSITION_INVALID");

        JsonNode unchanged = employeeDetail(admin, employeeId);
        assertThat(unchanged.get("employmentStatus").asString()).isEqualTo("ACTIVE");

        Session other = registerAndLogin("emp-lifecycle-other");
        assertThat(exchange(
                HttpMethod.DELETE, basePath, null, other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> provisioned = exchange(
                HttpMethod.POST, basePath + "/provision-user", null, admin.token());
        assertThat(provisioned.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> inactive = exchange(
                HttpMethod.PATCH,
                basePath + "/status",
                Map.of("employmentStatus", "INACTIVE"),
                admin.token());
        assertThat(inactive.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE, basePath, null, admin.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(exchange(
                HttpMethod.GET, basePath, null, admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Boolean userDeleted = owner.queryForObject(
                "SELECT is_deleted FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                Boolean.class, admin.tenantId(), email);
        assertThat(userDeleted).isTrue();

        ResponseEntity<JsonNode> loginAfterDelete = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", "StrongPass#2026"),
                        jsonHeaders(null)),
                JsonNode.class);
        assertThat(loginAfterDelete.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void deleteTerminatedEmployeeSucceeds() {
        Session admin = registerAndLogin("emp-lifecycle-term");
        String email = "lifecycle-term-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Tom", "Terminated");
        String basePath = "/api/v1/employees/" + employeeId;

        ResponseEntity<JsonNode> terminated = exchange(
                HttpMethod.PATCH,
                basePath + "/status",
                Map.of("employmentStatus", "TERMINATED"),
                admin.token());
        assertThat(terminated.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(exchange(
                HttpMethod.DELETE, basePath, null, admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(exchange(
                HttpMethod.GET, basePath, null, admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
