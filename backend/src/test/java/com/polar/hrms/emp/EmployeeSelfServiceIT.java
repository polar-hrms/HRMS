package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.tenant.entity.TenantUser;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import static org.mockito.Mockito.verify;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeSelfServiceIT extends Phase9ITSupport {

    private static final String NEW_PASSWORD = "FreshPass#2026";

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @MockitoBean
    private EmailService emailService;

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void identityResolutionPrefersTenantUserId() {
        Session admin = registerAndLogin("emp-identity");

        // Unprovisioned: the employee row has no tenant_user_id, so the
        // official-email fallback must resolve self-service.
        String fallbackEmail = "fallback-" + admin.slug() + "@example.com";
        Session fallback = createTenantUserWithRole(
                POSTGRES, admin, fallbackEmail, "EMPLOYEE", "Fay", "Fallback");
        ResponseEntity<JsonNode> fallbackMe = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, fallback.token());
        assertThat(fallbackMe.getStatusCode()).isEqualTo(HttpStatus.OK);
        String fallbackEmployeeId = fallbackMe.getBody().get("employeeId").asString();
        assertThat(ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT tenant_user_id FROM polar_emp.emp_employees
                WHERE employee_id = ?::uuid
                """, UUID.class, fallbackEmployeeId)).isNull();

        // Provisioned: once the link exists it is authoritative.
        String email = "identity-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Ida", "Identity");
        ResponseEntity<JsonNode> provisioned = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/provision-user",
                null,
                admin.token());
        assertThat(provisioned.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendOnboardingEmail(
                org.mockito.ArgumentMatchers.any(TenantUser.class),
                tokenCaptor.capture());
        assertThat(exchange(
                HttpMethod.POST,
                "/api/v1/auth/onboarding",
                Map.of("token", tokenCaptor.getValue(), "newPassword", NEW_PASSWORD),
                null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", NEW_PASSWORD), jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String employeeToken = login.getBody().accessToken();

        UUID tenantUserId = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT tenant_user_id FROM polar_emp.emp_employees
                WHERE employee_id = ?::uuid
                """, UUID.class, employeeId);
        assertThat(tenantUserId).isNotNull();

        // HR changes the official email after provisioning. The JWT still
        // carries the old email, so only the tenant_user_id link can resolve
        // this employee now.
        String changedEmail = "identity-changed-" + admin.slug() + "@example.com";
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/employees/" + employeeId,
                Map.of(
                        "firstName", "Ida",
                        "lastName", "Identity",
                        "officialEmail", changedEmail,
                        "dateOfJoining", java.time.LocalDate.now().minusDays(30).toString()),
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("officialEmail").asString()).isEqualTo(changedEmail);

        ResponseEntity<JsonNode> afterChange = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, employeeToken);
        assertThat(afterChange.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterChange.getBody().get("employeeId").asString()).isEqualTo(employeeId);
    }

    @Test
    void employeeCompletesOnboardingAndReachesSelfService() {
        Session admin = registerAndLogin("emp-self-service");
        String email = "self-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Sam", "Self");

        ResponseEntity<JsonNode> provisioned = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/provision-user",
                null,
                admin.token());
        assertThat(provisioned.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ArgumentCaptor<TenantUser> userCaptor = ArgumentCaptor.forClass(TenantUser.class);
        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendOnboardingEmail(userCaptor.capture(), tokenCaptor.capture());
        String onboardingToken = tokenCaptor.getValue();
        assertThat(userCaptor.getValue().getEmail()).isEqualTo(email);

        ResponseEntity<LoginResponse> before = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), jsonHeaders(null)),
                LoginResponse.class);
        assertThat(before.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> onboarding = exchange(
                HttpMethod.POST,
                "/api/v1/auth/onboarding",
                Map.of("token", onboardingToken, "newPassword", NEW_PASSWORD),
                null);
        assertThat(onboarding.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", NEW_PASSWORD), jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().emailVerified()).isTrue();
        assertThat(login.getBody().roles()).contains("EMPLOYEE");

        String token = login.getBody().accessToken();
        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, token);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("employeeId").asString()).isEqualTo(employeeId);

        ResponseEntity<JsonNode> reuse = exchange(
                HttpMethod.POST,
                "/api/v1/auth/onboarding",
                Map.of("token", onboardingToken, "newPassword", NEW_PASSWORD),
                null);
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(reuse.getBody().get("code").asString()).isEqualTo("INVALID_TOKEN");
    }
}
