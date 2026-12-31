package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeHistoryIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Test
    void recordsStatusDepartmentAndManagerChangesAndIsolatesTenants() {
        Session session = registerAndLogin("history");
        String departmentA = createDepartment(session, "ENG", "Engineering");
        String departmentB = createDepartment(session, "PROD", "Product");
        String managerA = createEmployeeFor(
                session, "manager-a-" + session.slug() + "@example.com", null, departmentA);
        String managerB = createEmployeeFor(
                session, "manager-b-" + session.slug() + "@example.com", null, departmentA);
        String employeeId = createEmployeeFor(
                session, "history-" + session.slug() + "@example.com", managerA, departmentA);

        ResponseEntity<JsonNode> status = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "ON_NOTICE"),
                session.token());
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/employees/" + employeeId,
                employeeRequest(
                        "history-" + session.slug() + "@example.com",
                        departmentB,
                        managerB),
                session.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> history = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/history",
                null,
                session.token());
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(history.getBody()).hasSize(3);

        JsonNode statusRow = findByChangeType(history.getBody(), "EMPLOYMENT_STATUS");
        assertThat(statusRow.get("oldValue").get("employmentStatus").asString())
                .isEqualTo("ACTIVE");
        assertThat(statusRow.get("newValue").get("employmentStatus").asString())
                .isEqualTo("ON_NOTICE");
        assertThat(statusRow.get("changedBy").asString()).isNotBlank();
        assertThat(statusRow.get("effectiveFrom").asString()).isNotBlank();

        JsonNode departmentRow = findByChangeType(history.getBody(), "DEPARTMENT");
        assertThat(departmentRow.get("oldValue").get("departmentId").asString())
                .isEqualTo(departmentA);
        assertThat(departmentRow.get("oldValue").get("departmentName").asString())
                .isEqualTo("Engineering");
        assertThat(departmentRow.get("newValue").get("departmentId").asString())
                .isEqualTo(departmentB);
        assertThat(departmentRow.get("newValue").get("departmentName").asString())
                .isEqualTo("Product");

        JsonNode managerRow = findByChangeType(history.getBody(), "REPORTING_MANAGER");
        assertThat(managerRow.get("oldValue").get("reportingManagerId").asString())
                .isEqualTo(managerA);
        assertThat(managerRow.get("newValue").get("reportingManagerId").asString())
                .isEqualTo(managerB);

        Session otherTenant = registerAndLogin("history-iso");
        ResponseEntity<JsonNode> isolated = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/history",
                null,
                otherTenant.token());
        assertThat(isolated.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void historyRowsRejectUpdateAndDeleteAtTheDatabase() {
        Session session = registerAndLogin("append");
        String employeeId = createEmployeeFor(
                session, "append-" + session.slug() + "@example.com", null, null);

        ResponseEntity<JsonNode> status = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "INACTIVE"),
                session.token());
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID historyId = owner.queryForObject(
                """
                        SELECT employee_history_id
                        FROM polar_emp.emp_employee_history
                        WHERE employee_id = ?
                        """,
                UUID.class,
                UUID.fromString(employeeId));
        assertThat(historyId).isNotNull();

        assertThatThrownBy(() -> owner.update(
                "UPDATE polar_emp.emp_employee_history SET change_reason = 'tampered' "
                        + "WHERE employee_history_id = ?",
                historyId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        assertThatThrownBy(() -> owner.update(
                "DELETE FROM polar_emp.emp_employee_history WHERE employee_history_id = ?",
                historyId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        Long remaining = owner.queryForObject(
                "SELECT count(*) FROM polar_emp.emp_employee_history WHERE employee_history_id = ?",
                Long.class,
                historyId);
        assertThat(remaining).isEqualTo(1L);
    }

    private JsonNode findByChangeType(JsonNode rows, String changeType) {
        for (JsonNode row : rows) {
            if (changeType.equals(row.get("changeType").asString())) {
                return row;
            }
        }
        throw new AssertionError("No history row with change type " + changeType);
    }

    private Session registerAndLogin(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String organizationName = "Org " + slug;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest registration = new TenantRegistrationRequest(
                organizationName,
                slug,
                "hello-" + slug + "@example.com",
                "HR Contact",
                "+91 90000 00000",
                "HR Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> registered = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(registration, jsonHeaders(null)),
                TenantRegistrationResponse.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_tenant.tenant_users SET email_verified = TRUE "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                registered.getBody().tenantId(), email);

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", PASSWORD),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);

        return new Session(login.getBody().accessToken(), email, slug);
    }

    private String createDepartment(Session session, String code, String name) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/org/departments",
                Map.of("departmentCode", code, "departmentName", name),
                session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("departmentId").asString();
    }

    private String createEmployeeFor(
            Session session, String officialEmail, String managerId, String departmentId) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(officialEmail, departmentId, managerId),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    private Map<String, Object> employeeRequest(
            String officialEmail, String departmentId, String managerId) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Test");
        body.put("lastName", "Employee");
        body.put("officialEmail", officialEmail);
        body.put("dateOfJoining", LocalDate.now().toString());
        body.put("contactNumber", "+91 90000 00000");
        if (departmentId != null) {
            body.put("departmentId", departmentId);
        }
        if (managerId != null) {
            body.put("reportingManagerId", managerId);
        }
        return body;
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, Object body, String accessToken) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, jsonHeaders(accessToken)),
                JsonNode.class);
    }

    private HttpHeaders jsonHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    private record Session(String token, String email, String slug) {
    }
}
